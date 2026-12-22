package com.donzyx.ide.engine.builders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Triggers a real GitHub Actions workflow_dispatch event for Cloud APK Build fallback
 * using the user's Keystore-stored GitHub PAT.
 */
class CloudBuildClient(private val client: OkHttpClient) {

    suspend fun triggerWorkflowDispatch(
        githubPat: String,
        ownerRepo: String,
        workflowFile: String = "android-build.yml",
        ref: String = "main",
        inputs: Map<String, String> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(githubPat.isNotBlank()) { "GitHub PAT is not configured. Add it in Settings > API Keys." }
            require(ownerRepo.contains("/")) { "Repository must be in owner/repo format." }
            val url = "https://api.github.com/repos/$ownerRepo/actions/workflows/$workflowFile/dispatches"
            val body = JSONObject()
                .put("ref", ref)
                .put("inputs", JSONObject(inputs))
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer ${githubPat.trim()}")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 204 || resp.isSuccessful) {
                    "Workflow dispatched on $ownerRepo ($ref) — check GitHub Actions for APK artifact."
                } else {
                    error("GitHub API HTTP ${resp.code}: ${resp.body?.string()?.take(240).orEmpty()}")
                }
            }
        }
    }
}
