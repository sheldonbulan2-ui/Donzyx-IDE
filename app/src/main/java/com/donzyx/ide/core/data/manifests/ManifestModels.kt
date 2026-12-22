package com.donzyx.ide.core.data.manifests

import kotlinx.serialization.Serializable

@Serializable
data class FreeModelsManifest(
    val version: String = "0",
    val updatedAt: String = "",
    val models: List<FreeModelEntry> = emptyList()
)

@Serializable
data class FreeModelEntry(
    val id: String,
    val name: String,
    val provider: String,
    val endpoint: String,
    val tier: String = "FREE_KEY_REQUIRED",
    val badge: String = "",
    val description: String = "",
    val contextWindow: Int = 32768,
    val supportsTools: Boolean = false
)

@Serializable
data class DistrosManifest(
    val version: String = "0",
    val distros: List<DistroEntry> = emptyList()
)

@Serializable
data class DistroEntry(
    val id: String,
    val name: String,
    val subtitle: String = "",
    val badge: String = "",
    val description: String = "",
    val libc: String = "glibc",
    val estimatedMb: Int = 0,
    val recommended: Boolean = false,
    val experimental: Boolean = false,
    val warning: String = "",
    val archUrl: String = "",
    val sha256: String = "",
    val armhfUrl: String = "",
    val armhfSha256: String = ""
)

@Serializable
data class LocalModelsManifest(
    val version: String = "0",
    val models: List<LocalModelEntry> = emptyList()
)

@Serializable
data class LocalModelEntry(
    val id: String,
    val name: String,
    val quantization: String = "Q4_K_M",
    val parameters: String = "",
    val sizeMb: Int = 0,
    val minRamGb: Int = 4,
    val recommendedRamGb: Int = 8,
    val description: String = "",
    val downloadUrl: String = "",
    val sha256: String = ""
)

@Serializable
data class UpdatesManifest(
    val latestVersion: String = "1.4.2-stable",
    val latestVersionCode: Int = 1084,
    val openCodeVersion: String = "2.1.4",
    val releasedAt: String = "",
    val downloadUrl: String = "",
    val changelog: List<String> = emptyList()
)
