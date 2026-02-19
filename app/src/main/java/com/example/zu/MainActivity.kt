package com.example.zu

import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.kittinunf.fuel.Fuel
import com.github.kittinunf.fuel.core.extensions.jsonBody
import com.github.kittinunf.result.Result
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

@Serializable
data class Tenant(
    val id: String? = null,
    val phone_number: String,
    val name: String,
    val room_number: String? = null,
    val created_at: String? = null
)

@Serializable
data class Payment(
    val id: String? = null,
    val tenant_id: String? = null,
    val phone_number: String,
    val amount: Int,
    val transaction_id: String? = null,
    val mpesa_receipt_number: String? = null,
    val status: String = "PENDING",
    val payment_date: String? = null,
    val checkout_request_id: String? = null,
    val merchant_request_id: String? = null,
    val result_description: String? = null
)

class MainActivity : AppCompatActivity() {

    // UI elements
    private lateinit var etName: EditText
    private lateinit var etPhone: EditText
    private lateinit var etAmount: EditText
    private lateinit var etRoomNumber: EditText
    private lateinit var btnPay: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var recyclerView: RecyclerView
    private lateinit var paymentsAdapter: PaymentsAdapter

    // Daraja Sandbox Credentials
    private val CONSUMER_KEY = "GZA6SLZtAG99AF5CjIxeygrKF1trHgAO4SBLXnDgh1gAAJFF"
    private val CONSUMER_SECRET = "tA6sGLiaP9R7dmGI0ON310avWspG89hsZW4ye5VDHjXxyOd4Rczq7Nici2RFmsdQ"
    private val SHORTCODE = "174379"
    private val PASSKEY = "408311cks" // passkey
    private val CALLBACK_URL = "https://your-ngrok-url.ngrok-free.app/mpesa/callback"

    // Supabase
    private val supabase = createSupabaseClient(
        supabaseUrl = "https://kpxgilhgwigywyrwtwjh.supabase.co",
        supabaseKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImtweGdpbGhnd2lneXd5cnd0d2poIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NDY2MjAwMDYsImV4cCI6MjA2MjE5NjAwNn0.aq7LnngqAjHgNVUpCsZe35-QdtAi-GQ7LbGlqHu8zgw"
    )

    private val mainScope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupRecyclerView()
        loadRecentPayments()
        setupPaymentStatusChecker()
    }

    private fun initViews() {
        etName = findViewById(R.id.etName)
        etPhone = findViewById(R.id.etPhone)
        etAmount = findViewById(R.id.etAmount)
        etRoomNumber = findViewById(R.id.etRoomNumber)
        btnPay = findViewById(R.id.btnPay)
        progressBar = findViewById(R.id.progressBar)
        recyclerView = findViewById(R.id.recyclerView)

        btnPay.setOnClickListener {
            val name = etName.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            val amount = etAmount.text.toString().trim()
            val roomNumber = etRoomNumber.text.toString().trim()

            if (!validateInput(name, phone, amount)) return@setOnClickListener

            val formattedPhone = formatPhoneNumber(phone)
            mainScope.launch {
                val tenantId = saveOrGetTenant(name, formattedPhone, roomNumber)
                if (tenantId != null) {
                    initiateStkPush(formattedPhone, amount.toInt(), tenantId)
                } else {
                    showToast("Failed to save tenant information")
                }
            }
        }
    }

    private fun setupRecyclerView() {
        paymentsAdapter = PaymentsAdapter { payment ->
            showPaymentDetails(payment)
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = paymentsAdapter
    }

    private suspend fun saveOrGetTenant(name: String, phone: String, roomNumber: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                // Check if tenant exists
                val existingTenants = supabase.from("tenants")
                    .select {
                        filter {
                            eq("phone_number", phone)
                        }
                    }
                    .decodeList<Tenant>()

                if (existingTenants.isNotEmpty()) {
                    return@withContext existingTenants.first().id
                }

                // Create new tenant
                val newTenant = Tenant(
                    phone_number = phone,
                    name = name,
                    room_number = roomNumber.ifBlank { null }
                )

                val result = supabase.from("tenants")
                    .insert(newTenant)
                    .decodeSingle<Tenant>()

                result.id
            } catch (e: Exception) {
                Log.e("Tenant", "Error saving tenant", e)
                null
            }
        }
    }

    private fun validateInput(name: String, phone: String, amount: String): Boolean {
        return when {
            name.isBlank() -> { showToast("Name is required"); false }
            phone.isBlank() -> { showToast("Phone number is required"); false }
            amount.isBlank() -> { showToast("Amount is required"); false }
            amount.toIntOrNull() == null || amount.toInt() < 1 -> {
                showToast("Enter a valid amount"); false
            }
            !phone.matches(Regex("^(0|7)\\d{8,9}$")) -> {
                showToast("Enter valid Kenyan phone (07xx xxx xxx)"); false
            }
            else -> true
        }
    }

    private fun formatPhoneNumber(phone: String): String {
        var cleaned = phone.replace("[^0-9]".toRegex(), "")
        when {
            cleaned.startsWith("0") -> {
                cleaned = "254" + cleaned.substring(1)
            }
            cleaned.startsWith("7") || cleaned.startsWith("1") -> {
                cleaned = "254$cleaned"
            }
        }
        return cleaned
    }

    private fun initiateStkPush(phone: String, amount: Int, tenantId: String) {
        setLoading(true)
        mainScope.launch {
            try {
                val token = withContext(Dispatchers.IO) { getAccessToken() }
                if (token == null) {
                    showToast("Failed to get access token")
                    setLoading(false)
                    return@launch
                }

                val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault()).format(Date())
                val passwordRaw = "$SHORTCODE$PASSKEY$timestamp"
                val password = Base64.encodeToString(passwordRaw.toByteArray(), Base64.NO_WRAP)

                val payload = JSONObject().apply {
                    put("BusinessShortCode", SHORTCODE.toInt())
                    put("Password", password)
                    put("Timestamp", timestamp)
                    put("TransactionType", "CustomerPayBillOnline")
                    put("Amount", amount)
                    put("PartyA", phone.toLong())
                    put("PartyB", SHORTCODE)
                    put("PhoneNumber", phone)
                    put("CallBackURL", CALLBACK_URL)
                    put("AccountReference", "TENANT${System.currentTimeMillis()}")
                    put("TransactionDesc", "Rent Payment")
                }

                val (_, _, result) = Fuel.post("https://sandbox.safaricom.co.ke/mpesa/stkpush/v1/processrequest")
                    .header("Authorization", "Bearer $token")
                    .jsonBody(payload.toString())
                    .responseString()

                withContext(Dispatchers.Main) {
                    when (result) {
                        is Result.Success -> {
                            val json = JSONObject(result.get())
                            if (json.optString("ResponseCode") == "0") {
                                val payment = Payment(
                                    tenant_id = tenantId,
                                    phone_number = phone,
                                    amount = amount,
                                    status = "PENDING",
                                    checkout_request_id = json.optString("CheckoutRequestID"),
                                    merchant_request_id = json.optString("MerchantRequestID")
                                )

                                mainScope.launch(Dispatchers.IO) {
                                    savePayment(payment)
                                }

                                showToast("STK Push sent! Check your phone for the M-PESA PIN prompt.")
                            } else {
                                showToast("Error: ${json.optString("errorMessage", "Unknown error")}")
                            }
                        }
                        is Result.Failure -> {
                            showToast("Failed: ${result.error.message}")
                            Log.e("STK", result.error.toString())
                        }
                    }
                    setLoading(false)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setLoading(false)
                    showToast("Error: ${e.message}")
                    Log.e("STK", "Exception", e)
                }
            }
        }
    }

    private suspend fun savePayment(payment: Payment) {
        try {
            supabase.from("payments").insert(payment)
            Log.d("Payment", "Payment saved")
            loadRecentPayments() // Refresh the list
        } catch (e: Exception) {
            Log.e("Payment", "Failed to save payment", e)
        }
    }

    private suspend fun getAccessToken(): String? {
        val creds = "$CONSUMER_KEY:$CONSUMER_SECRET"
        val basicAuth = Base64.encodeToString(creds.toByteArray(), Base64.NO_WRAP)

        return withContext(Dispatchers.IO) {
            try {
                val (_, _, result) = Fuel.get("https://sandbox.safaricom.co.ke/oauth/v1/generate?grant_type=client_credentials")
                    .header("Authorization", "Basic $basicAuth")
                    .responseString()

                when (result) {
                    is Result.Success -> JSONObject(result.get()).optString("access_token")
                    is Result.Failure -> {
                        Log.e("Token", "Failed: ${result.error}")
                        null
                    }
                }
            } catch (e: Exception) {
                Log.e("Token", "Exception", e)
                null
            }
        }
    }

    private fun setupPaymentStatusChecker() {
        mainScope.launch {
            while (true) {
                delay(TimeUnit.SECONDS.toMillis(10))
                loadRecentPayments() // Refresh payments list
            }
        }
    }

    private fun loadRecentPayments() {
        mainScope.launch {
            val payments = withContext(Dispatchers.IO) {
                try {
                    supabase.from("payments")
                        .select {
                            order("created_at", Order.DESCENDING)
                            limit(20)
                        }
                        .decodeList<Payment>()
                } catch (e: Exception) {
                    Log.e("Payments", "Failed to load payments", e)
                    emptyList()
                }
            }
            paymentsAdapter.submitList(payments)
            checkForNewPayments(payments)
        }
    }

    private fun checkForNewPayments(payments: List<Payment>) {
        val newPaidPayments = payments.filter {
            it.status == "COMPLETED"
        }

        newPaidPayments.forEach { payment ->
            notifyPaymentSuccess(payment)
        }
    }

    private fun notifyPaymentSuccess(payment: Payment) {
        showToast("✅ Payment received: KES ${payment.amount} from ${payment.phone_number}")
        showPaymentSuccessDialog(payment)
    }

    private fun showPaymentSuccessDialog(payment: Payment) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_payment_success, null)
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Payment Received!")
            .setView(dialogView)
            .setPositiveButton("OK") { _, _ -> }
            .create()

        dialogView.findViewById<TextView>(R.id.tvAmount).text = "Amount: KES ${payment.amount}"
        dialogView.findViewById<TextView>(R.id.tvPhone).text = "Phone: ${payment.phone_number}"
        dialogView.findViewById<TextView>(R.id.tvStatus).text = "Status: ${payment.status}"

        if (payment.mpesa_receipt_number != null) {
            dialogView.findViewById<TextView>(R.id.tvReceipt).text =
                "Receipt: ${payment.mpesa_receipt_number}"
        }

        dialog.show()
    }

    private fun showPaymentDetails(payment: Payment) {
        val status = when (payment.status) {
            "COMPLETED" -> "✅ Completed"
            "PENDING" -> "⏳ Pending"
            "FAILED" -> "❌ Failed"
            else -> payment.status
        }

        val message = """
            Amount: KES ${payment.amount}
            Phone: ${payment.phone_number}
            Status: $status
            Date: ${payment.payment_date ?: "N/A"}
            Receipt: ${payment.mpesa_receipt_number ?: "N/A"}
        """.trimIndent()

        android.app.AlertDialog.Builder(this)
            .setTitle("Payment Details")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnPay.isEnabled = !loading
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainScope.cancel()
    }
}


// RecyclerView Adapter for payments
class PaymentsAdapter(
    private val onItemClick: (Payment) -> Unit
) : RecyclerView.Adapter<PaymentsAdapter.PaymentViewHolder>() {

    private val payments = mutableListOf<Payment>()

    fun submitList(newPayments: List<Payment>) {
        payments.clear()
        payments.addAll(newPayments)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PaymentViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_payment, parent, false)
        return PaymentViewHolder(view)
    }

    override fun onBindViewHolder(holder: PaymentViewHolder, position: Int) {
        holder.bind(payments[position])
        holder.itemView.setOnClickListener { onItemClick(payments[position]) }
    }

    override fun getItemCount() = payments.size

    class PaymentViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvAmount: TextView = itemView.findViewById(R.id.tvAmount)
        private val tvPhone: TextView = itemView.findViewById(R.id.tvPhone)
        private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)
        private val tvDate: TextView = itemView.findViewById(R.id.tvDate)

        fun bind(payment: Payment) {
            tvAmount.text = "KES ${payment.amount}"
            tvPhone.text = payment.phone_number
            tvStatus.text = when (payment.status) {
                "COMPLETED" -> "✅ Paid"
                "PENDING" -> "⏳ Pending"
                "FAILED" -> "❌ Failed"
                else -> payment.status
            }
            tvDate.text = formatDate(payment.payment_date)
        }

        private fun formatDate(dateString: String?): String {
            if (dateString == null) return ""
            return try {
                val inputFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault())
                val outputFormat = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
                val date = inputFormat.parse(dateString)
                outputFormat.format(date ?: Date())
            } catch (e: Exception) {
                ""
            }
        }
    }
}
