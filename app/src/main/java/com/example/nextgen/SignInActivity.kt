package com.example.nextgen

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.widget.*
import android.widget.LinearLayout
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import java.util.concurrent.TimeUnit

class SignInActivity : AppCompatActivity() {

    // Firebase
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient: GoogleSignInClient

    // Phone auth (OTP) state
    private var forceToken: PhoneAuthProvider.ForceResendingToken? = null
    private var verificationId: String? = null

    private val functions by lazy { FirebaseFunctions.getInstance("asia-southeast1") }

    // UI
    private lateinit var emailOrUsernameEditText: EditText
    private lateinit var passwordEditText: EditText
    private lateinit var signInBt: Button
    private lateinit var btnGoogleSignIn: ImageButton
    private lateinit var textSignUp: TextView

    // Google Sign-In (only if you have an account connected to google already)
    private val googleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            handleGoogleAccount(account)
        } catch (e: Exception) {
            setButtonsEnabled(true)
            Toast.makeText(this, "Google sign-in failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_sign_in)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
            insets
        }


        // Firebase
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        // UI
        emailOrUsernameEditText = findViewById(R.id.usernameOrEmailTxt)
        passwordEditText = findViewById(R.id.passwordTxt)
        signInBt = findViewById(R.id.signInBt)
        textSignUp = findViewById(R.id.textSignUp)
        btnGoogleSignIn = findViewById(R.id.btnGoogleSignIn)

        // Sign up link
        textSignUp.text = HtmlCompat.fromHtml(getString(R.string.signUpText), HtmlCompat.FROM_HTML_MODE_LEGACY)
        textSignUp.setOnClickListener { startActivity(Intent(this, SignUpActivity::class.java)) }

        // Google Sign-In
        configureGoogleSignIn()
        btnGoogleSignIn.setOnClickListener {
            setButtonsEnabled(false)
            googleClient.signOut().addOnCompleteListener {
                googleLauncher.launch(googleClient.signInIntent)
            }
        }

        // Email/Username + Password
        signInBt.setOnClickListener {
            val input = emailOrUsernameEditText.text.toString().trim()
            val password = passwordEditText.text.toString()

            if (input.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please enter all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setButtonsEnabled(false)

            if (Patterns.EMAIL_ADDRESS.matcher(input).matches()) {
                signInWithEmail(input, password)
            } else {
                db.collection("NextGen")
                    .whereEqualTo("username", input)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { documents ->
                        val email = documents.documents.firstOrNull()?.getString("email")
                        if (!email.isNullOrEmpty()) {
                            signInWithEmail(email, password)
                        } else {
                            setButtonsEnabled(true)
                            Toast.makeText(this, "Username not found", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .addOnFailureListener {
                        setButtonsEnabled(true)
                        Toast.makeText(this, "Failed to connect to database", Toast.LENGTH_SHORT).show()
                    }
            }
        }

        // Forgot password
        findViewById<TextView>(R.id.forgotPass).setOnClickListener { startForgotPasswordFlow() }

    }

    override fun onStart() {
        super.onStart()
        auth.currentUser?.let {
            setButtonsEnabled(false)
            gatekeepAfterLogin(
                onPass = { goToDashboard() },
                onFail = { msg ->
                    googleClient.signOut()
                    auth.signOut()
                    setButtonsEnabled(true)
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    private fun dumpFirebaseConfig() {
        val opts = com.google.firebase.FirebaseApp.getInstance().options
        Log.i("CfgCheck",
            "pkg=${packageName} | " +
                    "projectId=${opts.projectId} | " +
                    "appId=${opts.applicationId} | " +
                    "apiKey=${opts.apiKey?.take(12)}… | " +
                    "default_web_client_id=${getString(
                        resources.getIdentifier("default_web_client_id","string",packageName)
                    )}"
        )
    }


    // Email and Password login

    private fun signInWithEmail(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener {
                Toast.makeText(this, "Login successful", Toast.LENGTH_SHORT).show()
                goToDashboard()
            }
            .addOnFailureListener { e ->
                setButtonsEnabled(true)
                Toast.makeText(this, "Authentication failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    // Google Sign In

    private fun configureGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleClient = GoogleSignIn.getClient(this, gso)
    }

    private fun handleGoogleAccount(acct: GoogleSignInAccount) {
        val credential = GoogleAuthProvider.getCredential(acct.idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener {
                gatekeepAfterLogin(
                    onPass = {
                        Toast.makeText(this, "Signed in with Google", Toast.LENGTH_SHORT).show()
                        goToDashboard()
                    },
                    onFail = { msg ->
                        googleClient.revokeAccess()
                        auth.signOut()
                        setButtonsEnabled(true)
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
            .addOnFailureListener { e ->
                setButtonsEnabled(true)
                Toast.makeText(this, "Firebase auth failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
    }

    private fun gatekeepAfterLogin(
        onPass: () -> Unit,
        onFail: (String) -> Unit
    ) {
        val u = auth.currentUser ?: return onFail("Not signed in.")
        db.collection("NextGen").document(u.uid).get()
            .addOnSuccessListener { d ->
                val linked = d.getBoolean("googleLinked") == true
                val emailMatches = d.getString("email")
                    ?.equals(u.email ?: "", ignoreCase = true) == true
                if (d.exists() && linked && emailMatches) onPass()
                else onFail("This Google account isn’t linked to a NextGen profile.")
            }
            .addOnFailureListener { e ->
                onFail("Couldn’t verify your profile: ${e.localizedMessage}")
            }
    }

    private fun goToDashboard() {
        startActivity(Intent(this, DashboardActivity::class.java))
        finish()
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        signInBt.isEnabled = enabled
        btnGoogleSignIn.isEnabled = enabled
    }

    // Forgot password function (otp)
    private fun startForgotPasswordFlow() {
        val identifier = emailOrUsernameEditText.text.toString().trim()
        if (identifier.isEmpty()) {
            Toast.makeText(this, "Enter your email or username first.", Toast.LENGTH_LONG).show()
            return
        }

        askLast4Plain { last4 ->
            functions.getHttpsCallable("lookupPhoneForReset")
                .call(mapOf("identifier" to identifier, "last4" to last4))
                .addOnSuccessListener { res ->
                    @Suppress("UNCHECKED_CAST")
                    val data = res.data as Map<*, *>
                    val uid = data["uid"] as String
                    val email = data["email"] as? String
                    val phoneE164 = data["phoneE164"] as String

                    sendOtpTo(
                        phoneE164,
                        onCodeSent = { /* dialog shown in askOtpThenVerify */ },
                        onVerified = {
                            askNewPassword { newPwd ->
                                resetPasswordViaFunction(
                                    targetUid = uid,
                                    newPassword = newPwd,
                                    onOk = {
                                        FirebaseAuth.getInstance().signOut()
                                        if (!email.isNullOrEmpty()) {
                                            FirebaseAuth.getInstance()
                                                .signInWithEmailAndPassword(email, newPwd)
                                                .addOnSuccessListener {
                                                    Toast.makeText(this, "Password updated.", Toast.LENGTH_LONG).show()
                                                    goToDashboard()
                                                }
                                                .addOnFailureListener {
                                                    Toast.makeText(this, "Password updated. Please sign in.", Toast.LENGTH_LONG).show()
                                                }
                                        } else {
                                            Toast.makeText(this, "Password updated. Please sign in.", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onErr = { msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
                                )
                            }
                        },
                        onErr = { msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
                    )
                }
                .addOnFailureListener { e ->
                    val fe = e as? com.google.firebase.functions.FirebaseFunctionsException
                    Toast.makeText(
                        this,
                        fe?.message ?: e.localizedMessage ?: "Request failed.",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun askLast4Plain(onOk: (String) -> Unit) {
        val input = EditText(this).apply {
            hint = "Last 4 digits of your phone"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            maxLines = 1
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Confirm your phone")
            .setView(input)
            .setPositiveButton("Continue") { dlg, _ ->
                val l4 = input.text.toString().trim()
                if (l4.length == 4) onOk(l4)
                else Toast.makeText(this, "Please enter exactly 4 digits.", Toast.LENGTH_LONG).show()
                dlg.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // Convert 0917xxxxxxx -> +63917xxxxxxx
    private fun normalizePH(local: String?): String? {
        if (local.isNullOrBlank()) return null
        val digits = local.replace("""\D+""".toRegex(), "")
        return when {
            digits.startsWith("0") && digits.length >= 10 -> "+63" + digits.drop(1)
            digits.startsWith("63") -> "+$digits"
            local.startsWith("+") -> local
            else -> null
        }
    }

    private fun last4(s: String): String {
        val d = s.replace("""\D+""".toRegex(), "")
        return if (d.length >= 4) d.takeLast(4) else d
    }

    private fun askLast4(phoneE164: String, onResult: (Boolean) -> Unit) {
        val input = EditText(this).apply {
            hint = "Enter last 4 digits of ${maskPhone(phoneE164)}"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            maxLines = 1
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Confirm your phone")
            .setView(input)
            .setPositiveButton("Confirm") { dlg, _ ->
                val ok = input.text.toString().trim() == last4(phoneE164)
                dlg.dismiss()
                onResult(ok)
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun maskPhone(e164: String): String {
        val last = e164.takeLast(4)
        return e164.take(6) + "••• ••" + last
    }

    private fun sendOtpTo(
        phoneE164: String,
        onCodeSent: () -> Unit,
        onVerified: () -> Unit,
        onErr: (String) -> Unit
    ) {
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(cred: PhoneAuthCredential) {
                signInWithPhoneCredential(cred, onVerified, onErr)
            }
            override fun onVerificationFailed(e: FirebaseException) {
                onErr(e.localizedMessage ?: "Verification failed")
            }
            override fun onCodeSent(
                vid: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                verificationId = vid
                forceToken = token
                onCodeSent()
                askOtpThenVerify(onVerified, onErr)
            }
        }

        val opts = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneE164)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(this)
            .setCallbacks(callbacks)
            .build()

        PhoneAuthProvider.verifyPhoneNumber(opts)
    }

    private fun askOtpThenVerify(onVerified: () -> Unit, onErr: (String) -> Unit) {
        val codeEt = EditText(this).apply {
            hint = "6-digit code"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Enter OTP")
            .setView(codeEt)
            .setPositiveButton("Verify") { dlg, _ ->
                val code = codeEt.text.toString().trim()
                val vid = verificationId
                if (vid.isNullOrBlank() || code.isEmpty()) {
                    onErr("Invalid code.")
                    return@setPositiveButton
                }
                val cred = PhoneAuthProvider.getCredential(vid, code)
                signInWithPhoneCredential(cred, onVerified, onErr)
                dlg.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun signInWithPhoneCredential(
        cred: PhoneAuthCredential,
        onVerified: () -> Unit,
        onErr: (String) -> Unit
    ) {
        auth.signInWithCredential(cred)
            .addOnSuccessListener { onVerified() }
            .addOnFailureListener { e -> onErr("OTP check failed: ${e.localizedMessage}") }
    }

    private fun askNewPassword(onOk: (String) -> Unit) {
        val et = EditText(this).apply {
            hint = "New password (min 6 chars)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val et2 = EditText(this).apply {
            hint = "Confirm password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(et); addView(et2)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Set new password")
            .setView(container)
            .setPositiveButton("Save") { dlg, _ ->
                val p1 = et.text.toString()
                val p2 = et2.text.toString()
                if (p1.length < 6) {
                    Toast.makeText(this, "Password must be at least 6 characters.", Toast.LENGTH_LONG).show()
                } else if (p1 != p2) {
                    Toast.makeText(this, "Passwords don’t match.", Toast.LENGTH_LONG).show()
                } else {
                    onOk(p1)
                    dlg.dismiss()
                }
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun resetPasswordViaFunction(
        targetUid: String,
        newPassword: String,
        onOk: () -> Unit,
        onErr: (String) -> Unit
    ) {
        functions.getHttpsCallable("resetPasswordForUid")
            .call(mapOf("targetUid" to targetUid, "newPassword" to newPassword))
            .addOnSuccessListener { onOk() }
            .addOnFailureListener { e -> onErr(e.message ?: "Reset failed") }
    }
}
