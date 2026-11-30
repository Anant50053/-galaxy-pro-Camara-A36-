package com.anant.a36procamera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object CloudEnhanceClient {
    private const val BASE_URL = "http://192.168.1.10:8000"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun enhanceOverInternet(
        bitmap: Bitmap,
        zoomRatio: Float,
        autoLighting: Boolean = true
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            val bytes = stream.toByteArray()

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    "capture.jpg",
                    bytes.toRequestBody("image/jpeg".toMediaType())
                )
                .addFormDataPart("zoom_ratio", zoomRatio.toString())
                .addFormDataPart("auto_lighting", autoLighting.toString())
                .build()

            val request = Request.Builder()
                .url("$BASE_URL/enhance")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("Server error: ${response.code}"))
                }
                val respBytes = response.body?.bytes()
                    ?: return@withContext Result.failure(Exception("Empty server response"))
                val decoded = BitmapFactory.decodeByteArray(respBytes, 0, respBytes.size)
                    ?: return@withContext Result.failure(Exception("Failed to decode enhanced image"))
                Result.success(decoded)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
