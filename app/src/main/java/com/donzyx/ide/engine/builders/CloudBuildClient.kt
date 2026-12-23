package com.donzyx.ide.engine.builders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class WorkflowRunSummary(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String,
    val htmlUrl: String
)

/**
 * Real GitHub Actions Cloud Build client for Android APK builds:
 * - Dispatches `workflow_dispatch` builds using the user's Keystore GitHub PAT
 * - Fetches live workflow run status so users can track & download APK artifacts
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
                    "Workflow dispatched on $ownerRepo ($ref). Tap Check Runs to track status."
                } else {
                    error("GitHub API HTTP ${resp.code}: ${resp.body?.string()?.take(240).orEmpty()}")
                }
            }
        }
    }

    suspend fun listWorkflowRuns(
        githubPat: String,
        ownerRepo: String
    ): Result<List<WorkflowRunSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            require(githubPat.isNotBlank()) { "GitHub PAT is not configured." }
            require(ownerRepo.contains("/")) { "Repository must be in owner/repo format." }
            val url = "https://api.github.com/repos/$ownerRepo/actions/runs?per_page=5"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer ${githubPat.trim()}")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("GitHub API HTTP ${resp.code}: ${raw.take(200)}")
                val arr = JSONObject(raw).optJSONArray("workflow_runs") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            WorkflowRunSummary(
                                id = obj.optLong("id"),
                                name = obj.optString("name", "Android Build"),
                                status = obj.optString("status", "unknown"),
                                conclusion = obj.optString("conclusion", "").ifBlank { "pending" },
                                htmlUrl = obj.optString("html_url")
                            )
                        )
                    }
                }
            }
        }
    }
}
