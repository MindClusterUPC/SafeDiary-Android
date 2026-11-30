package com.mindcluster.safediary.assistantai.infrastructure.remote.dto

import com.google.gson.annotations.SerializedName

data class MemoryFactDto(
    @SerializedName("id") val id: Long,
    @SerializedName("category") val category: String? = null,
    @SerializedName("factText") val factText: String,
    @SerializedName("recordedAt") val recordedAt: String? = null
)

data class MemoryOverviewDto(
    @SerializedName("memoryEnabled") val memoryEnabled: Boolean = true,
    @SerializedName("personalitySummary") val personalitySummary: String? = null,
    @SerializedName("personalityUpdatedAt") val personalityUpdatedAt: String? = null,
    @SerializedName("facts") val facts: List<MemoryFactDto> = emptyList()
)

data class UpdateMemorySettingRequestDto(
    @SerializedName("memoryEnabled") val memoryEnabled: Boolean
)
