package com.mindcluster.safediary.diary.infrastructure.repositories

import com.mindcluster.safediary.diary.domain.model.DiaryEntryAggregate
import com.mindcluster.safediary.diary.domain.repository.DiaryEntryRepository
import com.mindcluster.safediary.diary.infrastructure.local.dao.DiaryEntryDao
import com.mindcluster.safediary.diary.infrastructure.local.entity.DiaryEntryEntity
import com.mindcluster.safediary.diary.infrastructure.remote.RetrofitDiaryGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class OfflineFirstDiaryRepository(
    private val dao: DiaryEntryDao,
    private val remoteGateway: RetrofitDiaryGateway,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) : DiaryEntryRepository {

    private val entryLocks = ConcurrentHashMap<String, Mutex>()

    override fun getEntriesFlow(patientAccountId: Long): Flow<List<DiaryEntryAggregate>> {
        // Trigger a background remote sync whenever entries are requested
        coroutineScope.launch {
            syncPendingWithRemote(patientAccountId)
        }
        return dao.getAllFlow(patientAccountId).map { list ->
            list.map { it.toDomain() }
        }
    }

    override suspend fun getEntryByLocalId(localId: String): DiaryEntryAggregate? = withContext(Dispatchers.IO) {
        dao.getByLocalId(localId)?.toDomain()
    }

    override suspend fun saveEntry(entry: DiaryEntryAggregate): DiaryEntryAggregate = withContext(Dispatchers.IO) {
        val mutex = entryLocks.computeIfAbsent(entry.localId) { Mutex() }
        mutex.withLock {
            val now = System.currentTimeMillis()
            val existing = dao.getByLocalId(entry.localId)
            val resolvedRemoteId = entry.remoteId ?: existing?.remoteId
            val createdAt = existing?.createdAt ?: entry.createdAt
            val updated = entry.copy(
                remoteId = resolvedRemoteId,
                createdAt = createdAt,
                updatedAt = now,
                isSynced = false
            )

            // 1. Save locally to SQLite first
            dao.upsert(DiaryEntryEntity.fromDomain(updated))

            // 2. Sync with remote while holding the entry lock so remoteId is persisted before any next auto-save
            try {
                if (resolvedRemoteId != null) {
                    val res = remoteGateway.updateEntry(resolvedRemoteId, updated.title, updated.content)
                    if (res.isSuccess) {
                        val synced = updated.copy(isSynced = true)
                        dao.upsert(DiaryEntryEntity.fromDomain(synced))
                        return@withLock synced
                    }
                } else {
                    val res = remoteGateway.createEntry(
                        updated.patientAccountId,
                        updated.title,
                        updated.content,
                        updated.isVaulted
                    )
                    res.getOrNull()?.let { dto ->
                        val synced = updated.copy(remoteId = dto.id, isSynced = true)
                        dao.upsert(DiaryEntryEntity.fromDomain(synced))
                        dao.deleteDuplicatesForRemoteId(dto.id, updated.patientAccountId, updated.localId)
                        return@withLock synced
                    }
                }
            } catch (_: Exception) {
                // Offline-first: keep local entry pending sync
            }
            updated
        }
    }

    override suspend fun deleteEntry(localId: String) = withContext(Dispatchers.IO) {
        val mutex = entryLocks.computeIfAbsent(localId) { Mutex() }
        mutex.withLock {
            val existing = dao.getByLocalId(localId)
            dao.deleteByLocalId(localId)
            if (existing?.remoteId != null) {
                coroutineScope.launch {
                    try {
                        remoteGateway.deleteEntry(existing.remoteId)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override suspend fun syncPendingWithRemote(patientAccountId: Long) = withContext(Dispatchers.IO) {
        try {
            val remoteResult = remoteGateway.listEntries(patientAccountId)
            val remoteEntries = remoteResult.getOrNull() ?: return@withContext

            for (dto in remoteEntries) {
                val existing = dao.getByRemoteId(dto.id, patientAccountId)
                if (existing != null) {
                    dao.deleteDuplicatesForRemoteId(dto.id, patientAccountId, existing.localId)
                    if (existing.isSynced) {
                        val merged = existing.copy(
                            title = dto.title,
                            content = dto.content.orEmpty(),
                            isVaulted = dto.vaulted,
                            isSynced = true
                        )
                        dao.upsert(merged)
                    }
                } else {
                    val localKey = "remote_${dto.id}"
                    val byRemoteKey = dao.getByLocalId(localKey)
                    val now = System.currentTimeMillis()
                    val entity = DiaryEntryEntity(
                        localId = localKey,
                        remoteId = dto.id,
                        patientAccountId = dto.patientId,
                        title = dto.title,
                        content = dto.content.orEmpty(),
                        isVaulted = dto.vaulted,
                        createdAt = byRemoteKey?.createdAt ?: now,
                        updatedAt = byRemoteKey?.updatedAt ?: now,
                        isSynced = true
                    )
                    dao.upsert(entity)
                }
            }
        } catch (_: Exception) {}
    }
}
