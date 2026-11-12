package com.example.hikingapp

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.FormBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object TrailNetwork {
    val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequests = 4; maxRequestsPerHost = 4 })
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("User-Agent", "Trailbound/1.0 (Android; github.com/jcengstrom/hiking-app)").build())
        }.build()

    val mapClient = client.newBuilder().dispatcher(Dispatcher().apply { maxRequests = 4; maxRequestsPerHost = 4 }).build()
    private val searchClient = client.newBuilder().dispatcher(Dispatcher().apply { maxRequests = 2; maxRequestsPerHost = 1 })
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).build()

    suspend fun get(url: String): String = execute(Request.Builder().url(url).build(), client)
    suspend fun search(url: String, query: String? = null): String = execute(Request.Builder().url(url).apply {
        if (query != null) post(FormBody.Builder().add("data", query).build())
    }.build(), searchClient)

    private suspend fun execute(request: Request, connection: OkHttpClient): String = suspendCancellableCoroutine { continuation ->
        val call = connection.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use {
                        if (!it.isSuccessful) throw IOException("Request failed (${it.code}).")
                        it.body?.string() ?: throw IOException("Empty response.")
                    }
                    if (continuation.isActive) continuation.resume(text)
                } catch (exception: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(exception)
                }
            }
        })
    }
}
