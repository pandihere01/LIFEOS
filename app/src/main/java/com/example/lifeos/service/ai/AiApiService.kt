
package com.example.lifeos.service.ai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AiApiService {

    private const val BASE_URL = "http://127.0.0.1:8000"
    private const val CHAT_ENDPOINT = "$BASE_URL/chat"

    fun sendMessage(message: String): String {

        var connection: HttpURLConnection? = null

        try {
            connection = URL(CHAT_ENDPOINT)
                .openConnection() as HttpURLConnection

            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 180000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            val requestBody = JSONObject()
                .put("message", message)
                .toString()

            connection.outputStream.use { output ->
                output.write(requestBody.toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode

            val responseStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = responseStream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                throw Exception("Backend error ($responseCode): $responseText")
            }

            val jsonResponse = JSONObject(responseText)

            return jsonResponse.getString("response")

        } finally {
            connection?.disconnect()
        }
    }
}
