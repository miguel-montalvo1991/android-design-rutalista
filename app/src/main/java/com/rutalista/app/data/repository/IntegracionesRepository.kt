package com.rutalista.app.data.repository

import com.rutalista.app.data.model.GitHubRelease
import com.rutalista.app.data.model.GitHubNovedades
import com.rutalista.app.data.remote.GitHubApi
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class IntegracionesRepository(
    private val githubApi: GitHubApi = githubRetrofit.create(GitHubApi::class.java)
) {
    suspend fun obtenerNovedades(): Result<GitHubNovedades> = runCatching {
        val owner = "miguel-montalvo1991"
        val repo = "android-design-rutalista"
        GitHubNovedades(
            releases = githubApi.obtenerReleases(owner, repo),
            commits = githubApi.obtenerCommits(owner, repo)
        )
    }

    private companion object {
        val githubRetrofit: Retrofit by lazy {
            Retrofit.Builder()
                .baseUrl("https://api.github.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
    }
}
