package com.mindcluster.safediary.diary

import com.mindcluster.safediary.diary.domain.model.DiaryEntryAggregate
import com.mindcluster.safediary.diary.infrastructure.local.dao.DiaryEntryDao
import com.mindcluster.safediary.diary.infrastructure.local.entity.DiaryEntryEntity
import com.mindcluster.safediary.diary.infrastructure.remote.RetrofitDiaryGateway
import com.mindcluster.safediary.diary.infrastructure.remote.api.DiaryApiService
import com.mindcluster.safediary.diary.infrastructure.remote.dto.CreateDiaryEntryRequest
import com.mindcluster.safediary.diary.infrastructure.remote.dto.DiaryEntryDto
import com.mindcluster.safediary.diary.infrastructure.remote.dto.UpdateDiaryEntryRequest
import com.mindcluster.safediary.diary.infrastructure.repositories.OfflineFirstDiaryRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class OfflineFirstDiaryRepositoryTest {

    @Test
    fun repeatedAutoSavesUpdateExistingNoteInsteadOfCreatingNewEntries() = runBlocking {
        val dao = FakeDiaryEntryDao()
        val api = FakeDiaryApiService()
        val repo = OfflineFirstDiaryRepository(dao, RetrofitDiaryGateway(api))

        val draft = DiaryEntryAggregate.createDraft(patientAccountId = 7L)

        // First auto-save creates remote entry once
        val firstSaved = repo.saveEntry(draft.copy(title = "Día 1", content = "Hola"))
        assertEquals(1, api.createCalls.get())
        assertEquals(0, api.updateCalls.get())
        assertNotNull(firstSaved.remoteId)
        assertTrue(firstSaved.isSynced)

        // Subsequent auto-saves (even if a stale copy passes remoteId = null) must update, not re-create
        val secondSaved = repo.saveEntry(draft.copy(title = "Día 1", content = "Hola mundo", remoteId = null))
        val thirdSaved = repo.saveEntry(draft.copy(title = "Día 1", content = "Hola mundo!", remoteId = firstSaved.remoteId))

        assertEquals(1, api.createCalls.get())
        assertEquals(2, api.updateCalls.get())
        assertEquals(firstSaved.remoteId, secondSaved.remoteId)
        assertEquals(firstSaved.remoteId, thirdSaved.remoteId)
        assertEquals(1, dao.snapshot().size)
        assertEquals("Hola mundo!", dao.snapshot().single().content)
    }

    @Test
    fun syncPendingWithRemoteMergesByRemoteIdAndRemovesDuplicateRows() = runBlocking {
        val dao = FakeDiaryEntryDao()
        val api = FakeDiaryApiService()
        val repo = OfflineFirstDiaryRepository(dao, RetrofitDiaryGateway(api))

        val localUuid = "uuid-local-1"
        dao.upsert(
            DiaryEntryEntity(
                localId = localUuid,
                remoteId = 42L,
                patientAccountId = 7L,
                title = "Nota local",
                content = "Contenido inicial",
                isVaulted = false,
                createdAt = 1000L,
                updatedAt = 2000L,
                isSynced = true
            )
        )
        // Simulate legacy duplicate row previously inserted as remote_42
        dao.upsert(
            DiaryEntryEntity(
                localId = "remote_42",
                remoteId = 42L,
                patientAccountId = 7L,
                title = "Nota local",
                content = "Contenido inicial",
                isVaulted = false,
                createdAt = 2500L,
                updatedAt = 2500L,
                isSynced = true
            )
        )
        api.remoteStore[42L] = DiaryEntryDto(
            id = 42L,
            patientId = 7L,
            title = "Nota local",
            content = "Contenido sincronizado",
            vaulted = false,
            entryDate = "2026-11-29"
        )

        repo.syncPendingWithRemote(patientAccountId = 7L)

        val entries = dao.snapshot()
        assertEquals(1, entries.size)
        assertEquals(localUuid, entries.single().localId)
        assertEquals("Contenido sincronizado", entries.single().content)
    }

    @Test
    fun concurrentSavesForSameDraftSerializeAndOnlyCallCreateOnce() = runBlocking {
        val dao = FakeDiaryEntryDao()
        val api = FakeDiaryApiService(networkDelayMs = 40L)
        val repo = OfflineFirstDiaryRepository(dao, RetrofitDiaryGateway(api))

        val draft = DiaryEntryAggregate.createDraft(patientAccountId = 9L)
        val results = listOf("a", "ab", "abc").map { body ->
            async {
                repo.saveEntry(draft.copy(title = "Borrador", content = body))
            }
        }.awaitAll()

        assertEquals(1, api.createCalls.get())
        assertEquals(2, api.updateCalls.get())
        assertEquals(1, results.map { it.remoteId }.toSet().size)
        assertEquals(1, dao.snapshot().size)
    }

    private class FakeDiaryEntryDao : DiaryEntryDao {
        private val items = ConcurrentHashMap<String, DiaryEntryEntity>()
        private val flow = MutableStateFlow<List<DiaryEntryEntity>>(emptyList())

        private fun publish() {
            flow.value = items.values.sortedByDescending { it.updatedAt }
        }

        fun snapshot(): List<DiaryEntryEntity> = items.values.toList()

        override suspend fun upsert(entry: DiaryEntryEntity) {
            items[entry.localId] = entry
            publish()
        }

        override fun getAllFlow(patientAccountId: Long): Flow<List<DiaryEntryEntity>> =
            flow.map { list -> list.filter { it.patientAccountId == patientAccountId } }

        override suspend fun getByLocalId(localId: String): DiaryEntryEntity? = items[localId]

        override suspend fun getByRemoteId(remoteId: Long, patientAccountId: Long): DiaryEntryEntity? =
            items.values
                .filter { it.remoteId == remoteId && it.patientAccountId == patientAccountId }
                .sortedWith(
                    compareBy<DiaryEntryEntity> { it.localId.startsWith("remote_") }
                        .thenByDescending { it.updatedAt }
                )
                .firstOrNull()

        override suspend fun deleteDuplicatesForRemoteId(
            remoteId: Long,
            patientAccountId: Long,
            keepLocalId: String
        ) {
            items.entries.removeIf { (_, value) ->
                value.remoteId == remoteId &&
                    value.patientAccountId == patientAccountId &&
                    value.localId != keepLocalId
            }
            publish()
        }

        override suspend fun deleteByLocalId(localId: String) {
            items.remove(localId)
            publish()
        }

        override suspend fun getUnsyncedEntries(patientAccountId: Long): List<DiaryEntryEntity> =
            items.values.filter { !it.isSynced && it.patientAccountId == patientAccountId }
    }

    private class FakeDiaryApiService(
        private val networkDelayMs: Long = 0L
    ) : DiaryApiService {
        val createCalls = AtomicInteger(0)
        val updateCalls = AtomicInteger(0)
        private val nextId = AtomicInteger(100)
        val remoteStore = ConcurrentHashMap<Long, DiaryEntryDto>()

        override suspend fun listEntries(patientId: Long?): Response<List<DiaryEntryDto>> {
            val list = remoteStore.values.filter { patientId == null || it.patientId == patientId }
            return Response.success(list)
        }

        override suspend fun getEntryById(id: Long): Response<DiaryEntryDto> {
            val found = remoteStore[id] ?: return Response.error(404, "".toResponseBody(null))
            return Response.success(found)
        }

        override suspend fun createEntry(request: CreateDiaryEntryRequest): Response<DiaryEntryDto> {
            if (networkDelayMs > 0) delay(networkDelayMs)
            createCalls.incrementAndGet()
            val id = nextId.incrementAndGet().toLong()
            val dto = DiaryEntryDto(
                id = id,
                patientId = request.patientId,
                title = request.title,
                content = request.content,
                vaulted = request.vaulted,
                entryDate = "2026-11-29"
            )
            remoteStore[id] = dto
            return Response.success(dto)
        }

        override suspend fun updateEntry(id: Long, request: UpdateDiaryEntryRequest): Response<DiaryEntryDto> {
            if (networkDelayMs > 0) delay(networkDelayMs)
            updateCalls.incrementAndGet()
            val existing = remoteStore[id]
            val dto = (existing ?: DiaryEntryDto(id, 0L, request.title, request.content, false, "2026-11-29"))
                .copy(title = request.title, content = request.content)
            remoteStore[id] = dto
            return Response.success(dto)
        }

        override suspend fun deleteEntry(id: Long): Response<Unit> {
            remoteStore.remove(id)
            return Response.success(Unit)
        }
    }
}
