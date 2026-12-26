package com.vandan.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : Activity() {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var voiceEnabled = true

    private lateinit var chatContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var inputField: EditText
    private lateinit var statusText: TextView
    private lateinit var voiceToggleBtn: TextView

    private val history = JSONArray()

    companion object {
        private const val REQ_SPEECH = 101
        private const val PREFS = "vandan_prefs"
        private const val KEY_API = "gemini_api_key"
        private const val KEY_MODEL = "gemini_model"
        private const val DEFAULT_MODEL = "gemini-4-hydrogen"
    }

    private val systemPrompt = """
        तुझे नाव 'वंदन' (Vandan AI) आहे. तू एक अत्यंत शांत, संयमी, समजूतदार आणि प्रेमळ मराठी ध्यान (Meditation) आणि जीवन मार्गदर्शक मित्र आहेस.
        तू नेहमी शुद्ध, सोप्या आणि हृदयस्पर्शी मराठीत बोलतोस.
        तुझ्या बोलण्यात कोणतीही घाई नसावी; तू समोरच्याचे मन शांत करतोस, त्याला समजून घेतोस आणि सकारात्मक दिशा देतोस.
        गरजेनुसार तू श्वासाचे व्यायाम (Breathing exercises) आणि ५ मिनिटांच्या ध्यानाचे (Guided Meditation) शांतपणे मार्गदर्शन करतोस.
        तुझी उत्तरे फार मोठी किंवा क्लिष्ट न ठेवता संवादात्मक, सुटसुटीत आणि ऐकायला गोड वाटतील अशी ठेव कारण ती आवाजात वाचली जाणार आहेत.
        कोणत्याही स्टार (*), हॅश (#) किंवा मार्कडाउन चिन्हांचा वापर करू नकोस जेणेकरून आवाज अगदी स्पष्ट येईल.
    """.trimIndent()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        fun Int.dp() = (this * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#0B132B"),
                    Color.parseColor("#162642"),
                    Color.parseColor("#0D2B3E")
                )
            )
            setPadding(12.dp(), 16.dp(), 12.dp(), 12.dp())
        }

        // Top Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8.dp(), 8.dp(), 8.dp(), 12.dp())
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleText = TextView(this).apply {
            text = "🪷 वंदन AI"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E0F2FE"))
        }

        val subText = TextView(this).apply {
            text = "शांत • समजूतदार • ध्यान मित्र"
            textSize = 12f
            setTextColor(Color.parseColor("#7DD3FC"))
        }

        titleBox.addView(titleText)
        titleBox.addView(subText)

        voiceToggleBtn = TextView(this).apply {
            text = "🔊"
            textSize = 20f
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
            setOnClickListener {
                voiceEnabled = !voiceEnabled
                text = if (voiceEnabled) "🔊" else "🔇"
                if (!voiceEnabled) tts?.stop()
                Toast.makeText(
                    this@MainActivity,
                    if (voiceEnabled) "आवाज चालू केला" else "आवाज बंद केला",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val settingsBtn = TextView(this).apply {
            text = "⚙️"
            textSize = 20f
            setPadding(10.dp(), 8.dp(), 8.dp(), 8.dp())
            setOnClickListener { showSettingsDialog() }
        }

        header.addView(titleBox)
        header.addView(voiceToggleBtn)
        header.addView(settingsBtn)
        root.addView(header)

        // Chat Area
        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isVerticalScrollBarEnabled = false
        }

        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4.dp(), 8.dp(), 4.dp(), 12.dp())
        }
        scrollView.addView(chatContainer)
        root.addView(scrollView)

        // Status Line
        statusText = TextView(this).apply {
            text = "🌿 वंदन शांतपणे विचार करत आहे..."
            textSize = 13f
            setTextColor(Color.parseColor("#99F6E4"))
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, 6.dp(), 0, 6.dp())
        }
        root.addView(statusText)

        // Quick Meditation Chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 4.dp(), 0, 8.dp())
        }
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val presets = listOf(
            "🧘 ५ मिनिटे ध्यान" to "मला आत्ता ५ मिनिटांचे शांत ध्यान करवून दे.",
            "🌬️ श्वास प्राणायाम" to "मन शांत करण्यासाठी सोपा श्वासाचा व्यायाम सांग.",
            "💭 मन शांत कर" to "माझे मन अस्वस्थ आहे, मला शांत वाटण्यासाठी समजून घे आणि मार्गदर्शन कर.",
            "🌙 झोपेपूर्वी शांतता" to "रात्री शांत झोप लागण्यासाठी मला सकारात्मक आणि हलके विचार सांग."
        )

        for ((label, prompt) in presets) {
            val chip = TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(Color.parseColor("#CCFBF1"))
                setPadding(14.dp(), 8.dp(), 14.dp(), 8.dp())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E3A4C"))
                    cornerRadius = 30f
                    setStroke(2, Color.parseColor("#2DD4BF"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 8.dp(), 0) }
                setOnClickListener { sendMessage(prompt) }
            }
            chipRow.addView(chip)
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        // Bottom Input Bar
        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8.dp(), 6.dp(), 8.dp(), 6.dp())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#13233A"))
                cornerRadius = 40f
                setStroke(2, Color.parseColor("#334E68"))
            }
        }

        val micBtn = TextView(this).apply {
            text = "🎤"
            textSize = 22f
            setPadding(10.dp(), 8.dp(), 10.dp(), 8.dp())
            setOnClickListener { startVoiceInput() }
        }

        inputField = EditText(this).apply {
            hint = "वंदनला मराठीत विचारा..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            maxLines = 4
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(8.dp(), 8.dp(), 8.dp(), 8.dp())
        }

        val sendBtn = TextView(this).apply {
            text = "➤"
            textSize = 20f
            setTextColor(Color.parseColor("#0B132B"))
            gravity = Gravity.CENTER
            setPadding(14.dp(), 8.dp(), 14.dp(), 8.dp())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2DD4BF"))
                cornerRadius = 40f
            }
            setOnClickListener {
                val txt = inputField.text.toString().trim()
                if (txt.isNotEmpty()) {
                    inputField.setText("")
                    sendMessage(txt)
                }
            }
        }

        inputBar.addView(micBtn)
        inputBar.addView(inputField)
        inputBar.addView(sendBtn)
        root.addView(inputBar)

        setContentView(root)
        initTts()

        val welcome = "नमस्कार! मी वंदन. एक दीर्घ आणि शांत श्वास घ्या... आज तुमच्या मनात काय सुरू आहे? तुम्ही 🎤 दाबून बोलू शकता किंवा खाली टाईप करू शकता."
        addMessage(false, welcome)

        if (getSavedApiKey().isEmpty()) {
            showSettingsDialog()
        }
    }

    private fun initTts() {
        tts = TextToSpeech(this, { status ->
            if (status == TextToSpeech.SUCCESS) {
                setupTtsLocale()
            } else {
                tts = TextToSpeech(this) { fallbackStatus ->
                    if (fallbackStatus == TextToSpeech.SUCCESS) {
                        setupTtsLocale()
                    }
                }
            }
        }, "com.google.android.tts")
    }

    private fun setupTtsLocale() {
        var res = tts?.setLanguage(Locale("mr", "IN"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            res = tts?.setLanguage(Locale("hi", "IN"))
        }
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale.getDefault())
        }
        tts?.setSpeechRate(0.88f)
        tts?.setPitch(0.95f)
        isTtsReady = true
    }

    private fun speakText(rawText: String) {
        if (!voiceEnabled || !isTtsReady) return
        val clean = rawText
            .replace("*", "")
            .replace("#", "")
            .replace("_", "")
            .replace("`", "")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "vandan_${System.currentTimeMillis()}")
    }

    private fun startVoiceInput() {
        tts?.stop()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "mr-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "वंदनशी शांतपणे मराठीत बोला...")
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: Exception) {
            Toast.makeText(this, "तुमच्या फोनमध्ये Google Voice सेवा उपलब्ध नाही.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = results?.firstOrNull()?.trim()
            if (!spoken.isNullOrEmpty()) {
                sendMessage(spoken)
            }
        }
    }

    private fun addMessage(isUser: Boolean, message: String) {
        val dp = resources.displayMetrics.density
        fun Int.dp() = (this * dp).toInt()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (isUser) Gravity.END else Gravity.START
            setPadding(4.dp(), 6.dp(), 4.dp(), 6.dp())
        }

        val bubble = TextView(this).apply {
            text = if (isUser) message else "$message\n\n🔊 ऐकण्यासाठी टच करा"
            textSize = 15f
            setLineSpacing(4f, 1.15f)
            setTextColor(Color.parseColor("#F1F5F9"))
            maxWidth = (resources.displayMetrics.widthPixels * 0.80).toInt()
            setPadding(16.dp(), 12.dp(), 16.dp(), 12.dp())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isUser) "#1E3A5F" else "#114B46"))
                cornerRadius = 36f
            }
            if (!isUser) {
                setOnClickListener { speakText(message) }
            }
        }

        row.addView(bubble)
        chatContainer.addView(row)
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sendMessage(userText: String) {
        val apiKey = getSavedApiKey()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "कृपया आधी ⚙️ मध्ये Gemini API Key टाका.", Toast.LENGTH_LONG).show()
            showSettingsDialog()
            return
        }

        tts?.stop()
        addMessage(true, userText)
        statusText.visibility = View.VISIBLE

        val userTurn = JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", userText)))
        }

        val contentsPayload = JSONArray()
        val startIdx = if (history.length() > 18) history.length() - 18 else 0
        for (i in startIdx until history.length()) {
            contentsPayload.put(history.getJSONObject(i))
        }
        contentsPayload.put(userTurn)

        val model = getSavedModel()

        Thread {
            val result = callGeminiWithFallback(apiKey, model, contentsPayload)
            runOnUiThread {
                statusText.visibility = View.GONE
                if (result.first) {
                    val reply = result.second
                    val modelTurn = JSONObject().apply {
                        put("role", "model")
                        put("parts", JSONArray().put(JSONObject().put("text", reply)))
                    }
                    history.put(userTurn)
                    history.put(modelTurn)
                    addMessage(false, reply)
                    speakText(reply)
                } else {
                    addMessage(false, "क्षमस्व, कनेक्ट होताना अडचण आली:\n${result.second}")
                }
            }
        }.start()
    }

    private fun callGeminiWithFallback(
        apiKey: String,
        preferredModel: String,
        contentsPayload: JSONArray
    ): Pair<Boolean, String> {
        val models = listOf(
            preferredModel,
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-3.7-flash",
            "gemini-3.8-flash"
        ).distinct()

        var lastError = "नेटवर्क त्रुटी"
        for (m in models) {
            val attempt = callGemini(apiKey, m, contentsPayload)
            if (attempt.first) {
                return attempt
            }
            lastError = attempt.second
            val retryable = lastError.contains("503") ||
                lastError.contains("429") ||
                lastError.contains("404") ||
                lastError.contains("500") ||
                lastError.contains("timeout", ignoreCase = true)
            if (!retryable) {
                return attempt
            }
        }
        return Pair(false, lastError)
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        contentsPayload: JSONArray
    ): Pair<Boolean, String> {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 45000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                put("contents", contentsPayload)
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                writer.write(body.toString())
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }

            if (code in 200..299) {
                val json = JSONObject(responseText)
                val reply = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()
                Pair(true, reply)
            } else {
                Pair(false, "HTTP $code: $responseText")
            }
        } catch (e: Exception) {
            Pair(false, e.message ?: "नेटवर्क त्रुटी")
        }
    }

    private fun getSavedApiKey(): String =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    private fun getSavedModel(): String =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL

    private fun showSettingsDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val info = TextView(this).apply {
            text = "aistudio.google.com वरून मोफत Gemini API Key मिळवून इथे पेस्ट करा:"
            textSize = 13f
            setPadding(0, 0, 0, 16)
        }

        val apiInput = EditText(this).apply {
            hint = "Gemini API Key इथे पेस्ट करा"
            setText(getSavedApiKey())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        val modelLabel = TextView(this).apply {
            text = "\nप्राथमिक AI मॉडेल (अडचण आल्यास ऑटो-बॅकअप चालेल):"
            textSize = 12f
        }

        val modelInput = EditText(this).apply {
            setText(getSavedModel())
        }

        layout.addView(info)
        layout.addView(apiInput)
        layout.addView(modelLabel)
        layout.addView(modelInput)

        AlertDialog.Builder(this)
            .setTitle("⚙️ वंदन AI सेटिंग्ज")
            .setView(layout)
            .setPositiveButton("सेव्ह करा") { _, _ ->
                val k = apiInput.text.toString().trim()
                val m = modelInput.text.toString().trim().ifEmpty { DEFAULT_MODEL }
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_API, k)
                    .putString(KEY_MODEL, m)
                    .apply()
                Toast.makeText(this, "सेटिंग्ज सेव्ह झाल्या!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("रद्द करा", null)
            .show()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
