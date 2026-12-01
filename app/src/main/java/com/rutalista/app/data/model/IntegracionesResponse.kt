package com.rutalista.app.data.model

import com.google.gson.annotations.SerializedName

data class GitHubRelease(
    @SerializedName("tag_name") val tag: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerializedName("html_url") val url: String = "",
    @SerializedName("published_at") val publishedAt: String? = null,
    @SerializedName("prerelease") val prerelease: Boolean = false
)

data class GitHubCommit(
    val sha: String = "",
    @SerializedName("html_url") val url: String = "",
    val commit: GitHubCommitInfo = GitHubCommitInfo()
)

data class GitHubCommitInfo(
    val message: String = "",
    val author: GitHubCommitAuthor? = null
)

data class GitHubCommitAuthor(val date: String? = null)

data class GitHubNovedades(
    val releases: List<GitHubRelease>,
    val commits: List<GitHubCommit>
)
