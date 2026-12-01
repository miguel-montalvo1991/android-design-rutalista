package com.rutalista.app.data.remote

import com.rutalista.app.data.model.GitHubRelease
import com.rutalista.app.data.model.GitHubCommit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path

interface GitHubApi {
    @GET("repos/{owner}/{repo}/releases?per_page=5")
    suspend fun obtenerReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Accept") accept: String = "application/vnd.github+json",
        @Header("X-GitHub-Api-Version") version: String = "2022-11-28"
    ): List<GitHubRelease>

    @GET("repos/{owner}/{repo}/commits?per_page=5")
    suspend fun obtenerCommits(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Accept") accept: String = "application/vnd.github+json",
        @Header("X-GitHub-Api-Version") version: String = "2022-11-28"
    ): List<GitHubCommit>
}
