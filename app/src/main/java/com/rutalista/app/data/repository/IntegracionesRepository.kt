package com.rutalista.app.data.repository

import com.rutalista.app.BuildConfig
import com.rutalista.app.data.model.GeminiContent
import com.rutalista.app.data.model.GeminiPart
import com.rutalista.app.data.model.GeminiRequest
import com.rutalista.app.data.model.GitHubRelease
import com.rutalista.app.data.model.GitHubNovedades
import com.rutalista.app.data.remote.GeminiTextApi
import com.rutalista.app.data.remote.GitHubApi
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class IntegracionesRepository(
    private val githubApi: GitHubApi = githubRetrofit.create(GitHubApi::class.java),
    private val geminiApi: GeminiTextApi = geminiRetrofit.create(GeminiTextApi::class.java)
) {
    suspend fun obtenerNovedades(): Result<GitHubNovedades> = runCatching {
        val owner = "miguel-montalvo1991"
        val repo = "android-design-rutalista"
        GitHubNovedades(
            releases = githubApi.obtenerReleases(owner, repo),
            commits = githubApi.obtenerCommits(owner, repo)
        )
    }

    suspend fun recomendarJornada(prompt: String): Result<String> {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("Configura GEMINI_API_KEY en local.properties para activar Gemini."))
        }

        return runCatching {
            val response = geminiApi.generarContenido(
                apiKey,
                GeminiRequest(listOf(GeminiContent(listOf(GeminiPart(prompt)))))
            )
            response.candidates.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text.takeIf(String::isNotBlank) }
                ?.joinToString("\n")
                ?.takeIf(String::isNotBlank)
                ?: error("Gemini no devolvió una recomendación. Inténtalo de nuevo.")
        }.recoverCatching { error ->
            when (error) {
                is retrofit2.HttpException -> when (error.code()) {
                    400, 401, 403 -> throw IllegalStateException("Gemini rechazó la clave o la solicitud. Revisa la configuración de la API.")
                    429 -> throw IllegalStateException("Gemini alcanzó el límite de consultas. Inténtalo más tarde.")
                    else -> throw IllegalStateException("Gemini no pudo responder (error ${error.code()}).")
                }
                else -> throw error
            }
        }
    }

    private companion object {
        val githubRetrofit: Retrofit by lazy {
            Retrofit.Builder()
                .baseUrl("https://api.github.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
        val geminiRetrofit: Retrofit by lazy {
            Retrofit.Builder()
                .baseUrl("https://generativelanguage.googleapis.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
    }
}
