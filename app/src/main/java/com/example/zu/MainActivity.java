package com.example.zu

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.kittinunf.fuel.Fuel
import com.github.kittinunf.fuel.core.extensions.jsonBody
import com.github.kittinunf.result.Result
import io.supabase.createSupabaseClient
import io.supabase.postgrest.query.Returning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    // --- UI Elements ---
    private lateinit var nameEditText: EditText
    private lateinit var phoneEditText: EditText
    private lateinit var amountEditText: EditText
    private lateinit var payButton: Button
    private lateinit var progressBar: ProgressBar

    // --- M-Pesa Credentials (Replace with your actual sandbox credentials) ---
    // IMPORTANT: In a real app, DO NOT store these here. Use a secure backend.
    private val consumerKey = "YOUR_CONSUMER_KEY"
    private val consumerSecret = "YOUR_CONSUMER_SECRET"
    private val businessShortCode = "174379" // Test shortcode
    private val passkey = "YOUR_MESA_PASSKEY"
    private val callbackUrl = "https://your-ngrok-url/mpesa_callback" // Replace with your callback URL

    // --- Supabase Client (Replace with your credentials) ---
    // IMPORTANT: Store these securely, e.g., in local.properties
    private val supabase = createSupabaseClient(
            supabaseUrl = "https://kpxgilhgwigywyrwtwjh.supabase.co",
            supabaseKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImtweGdpbGhnd2lneXd5cnd0d2poIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NDY2MjAwMDYsImV4cCI6MjA2MjE5NjAwNn0.aq7LnngqAjHgNVUpCsZe35-QdtAi-GQ7LbGlqHu8zgw"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize UI elements from the layout
        nameEditText = findViewById(R.id.nameEditText)
        phoneEditText = findViewById(R.id.phoneEditText)
        amountEditText = findViewById(R.id.amountEditText)
        payButton = findViewById(R.id.payButton)
        progressBar = findViewById(R.id.progressBar)

        // Set a listener for the pay button
        payButton.setOnClickListener {
            val name = nameEditText.text.toString()
            val phone = phoneEditText.text.toString()
            val amount = amountEditText.text.toString()

            if (validateInput(name, phone, amount)) {
                // If input is valid, start the payment process
                initiateStkPush(phone, amount)
            }
        }
    }

    private fun validateInput(name: String, phone: String, amount: String): Boolean {
        if (name.isBlank() || phone.isBlank() || amount.isBlank()) {
            showToast("All fields are required.")
            return false
        }
        if (phone.length < 10) {
            showToast("Please enter a valid M-Pesa phone number.")
            return false
        }
        return true
    }

    private fun initiateStkPush(phoneNumber: String, amount: String) {
        setLoading(true)
        // Use coroutines to run network operations on a background thread
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Get Access Token from Safaricom
                val token = getAccessToken()
                if (token == null) {
                    showToast("Authentication failed. Could not get access token.")
                    setLoading(false)
                    return@launch
                }

                // 2. Prepare the STK Push request payload
                val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault()).format(Date())
                val password = Base64.getEncoder().encodeToString("$businessShortCode$passkey$timestamp".toByteArray())

                val stkPayload = JSONObject().apply {
                    put("BusinessShortCode", 174379)
                    put("Password", 'MTc0Mzc5YmZiMjc5ZjlhYTliZGJjZjE1OGU5N2RkNzFhNDY3Y2QyZTBjODkzMDU5YjEwZjc4ZTZiNzJhZGExZWQyYzkxOTIwMjEwNjI4MDkyNDA4')
                    put("Timestamp", timestamp)
                    put("TransactionType", "CustomerPayBillOnline")
                    put("Amount", amount)
                    put("PartyA", phoneNumber) // Customer's phone
                    put("PartyB", businessShortCode) // Your paybill
                    put("PhoneNumber", phoneNumber)
                    put("CallBackURL", callbackUrl)
                    put("AccountReference", "RentPayment")
                    put("TransactionDesc", "Payment of rent")
                }

                // 3. Make the STK Push API call
                val (_, _, result) = Fuel.post("https://sandbox.safaricom.co.ke/mpesa/stkpush/v1/processrequest")
                        .header("Authorization", "Bearer $token")
                        .jsonBody(stkPayload.toString())
                        .responseString()

                // Switch back to the main thread to update the UI
                withContext(Dispatchers.Main) {
                    setLoading(false)
                    when (result) {
                        is Result.Success -> {
                            val responseJson = JSONObject(result.get())
                            val responseCode = responseJson.optString("ResponseCode")
                            if (responseCode == "0") {
                                showToast("STK push sent successfully. Please enter your PIN.")
                                // Save the pending transaction to your database
                                savePaymentAttempt(phoneNumber, amount)
                            } else {
                                val errorMessage = responseJson.optString("errorMessage", "An unknown error occurred.")
                                showToast("Error: $errorMessage")
                            }
                        }
                        is Result.Failure -> {
                            showToast("STK push failed: ${result.error.message}")
                            Log.e("MpesaFailure", result.error.toString())
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setLoading(false)
                    showToast("An unexpected error occurred.")
                    Log.e("MpesaException", "Error during STK push", e)
                }
            }
        }
    }

    private suspend fun getAccessToken(): String? {
            val credentials = Base64.getEncoder().encodeToString("$consumerKey:$consumerSecret".toByteArray())
            val (_, _, result) = Fuel.get("https://sandbox.safaricom.co.ke/oauth/v1/generate?grant_type=client_credentials")
                    .header("Authorization", "Basic $credentials")
                    .responseString()

    return when (result) {
        is Result.Success -> JSONObject(result.get()).optString("access_token")
        is Result.Failure -> {
            Log.e("MpesaAuth", "Failed to get token: ${result.error.message}")
            null
        }
    }
    }

    private fun savePaymentAttempt(phone: String, amount: String) {
        // Save the initial transaction details to your Supabase 'payments' table
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val paymentData = mapOf(
                        "tenant_phone" to phone,
                        "amount" to amount.toInt(),
                        "status" to "PENDING" // This status will be updated by your backend callback
                )
                // Assumes your table is named 'payments'
                supabase.from("payments").insert(paymentData, returning = Returning.MINIMAL)

                withContext(Dispatchers.Main) {
                    Log.d("Supabase", "Payment attempt for $phone saved successfully.")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e("SupabaseError", "Error saving to Supabase", e)
                    showToast("Could not save payment record.")
                }
            }
        }
    }

    private fun setLoading(isLoading: Boolean) {
        // Show or hide the progress bar on the main UI thread
        runOnUiThread {
            progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
            payButton.isEnabled = !isLoading
        }
    }

    private fun showToast(message: String) {
        // Show toast messages on the main UI thread
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }
}