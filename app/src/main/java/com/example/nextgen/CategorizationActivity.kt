package com.example.nextgen

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class CategorizationActivity : AppCompatActivity() {
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_categorization)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // For moving between sections of Sign Up
        val sectionOne = findViewById<ScrollView>(R.id.sectionOne)
        val sectionTwo = findViewById<ScrollView>(R.id.sectionTwo)
        val sectionThree = findViewById<ScrollView>(R.id.sectionThree)
        val sectionFour = findViewById<ScrollView>(R.id.sectionFour)
        val sectionFive = findViewById<ScrollView>(R.id.sectionFive)

        val proceed1Bt = findViewById<Button>(R.id.proceed1Bt)
        val proceed2Bt = findViewById<Button>(R.id.proceed2Bt)
        val proceed3Bt = findViewById<Button>(R.id.proceed3Bt)
        val proceed4Bt = findViewById<Button>(R.id.proceed4Bt)

        proceed1Bt.setOnClickListener {
            sectionOne.visibility = View.GONE
            sectionTwo.visibility = View.VISIBLE
        }

        proceed2Bt.setOnClickListener {
            sectionTwo.visibility = View.GONE
            sectionThree.visibility = View.VISIBLE
        }

        proceed3Bt.setOnClickListener {
            sectionThree.visibility = View.GONE
            sectionFour.visibility = View.VISIBLE
        }

        proceed4Bt.setOnClickListener {
            sectionFour.visibility = View.GONE
            sectionFive.visibility = View.VISIBLE
        }

        // For choosing of category
        // 1. Question1: What best describes your current goal regarding pregnancy?
        val choices1 = findViewById<RadioGroup>(R.id.choices1)
        val choice11 = findViewById<RadioButton>(R.id.choice11) //"I want to get pregnant soon"
        val choice12 = findViewById<RadioButton>(R.id.choice12) //"I'm considering getting pregnant in the future"
        val choice13 = findViewById<RadioButton>(R.id.choice13) //"I want to avoid pregnancy right now"
        val choice14 = findViewById<RadioButton>(R.id.choice14) //"I never want to get pregnant"
        val choice15 = findViewById<RadioButton>(R.id.choice15) //"I'm unsure / I'm still thinking about it"

        // 2. Question2 : Are you currently trying to concieve?
        val choices2 = findViewById<RadioGroup>(R.id.choices2)
        val choice21 = findViewById<RadioButton>(R.id.choice21) //"Yes"
        val choice22 = findViewById<RadioButton>(R.id.choice22) //"No"
        val choice23 = findViewById<RadioButton>(R.id.choice23) //"Not yet, but planning to start soon"
        val choice24 = findViewById<RadioButton>(R.id.choice24) //"No, and I want to prevent pregancy"

        // 3. Question3 : Are you current using any birth control methods?
        val choices3 = findViewById<RadioGroup>(R.id.choices3)
        val choice31 = findViewById<RadioButton>(R.id.choice31) //"Yes - hormonal (e.g., pill, patch, IUD, implant)"
        val choice32 = findViewById<RadioButton>(R.id.choice32) //"Yes - barrier (e.g., condoms)"
        val choice33 = findViewById<RadioButton>(R.id.choice33) //"Yes - natural (e.g., fertility tracking, withdrawal)"
        val choice34 = findViewById<RadioButton>(R.id.choice34) //"No, but I want to start"
        val choice35 = findViewById<RadioButton>(R.id.choice35) //"No, and I don't plan to"

        // 4. Question4 : Have you consulted with a healthcare provider about your reproductive goals?
        val choices4 = findViewById<RadioGroup>(R.id.choices4)
        val choice41 = findViewById<RadioButton>(R.id.choice41) //"Yes - about getting pregnant"
        val choice42 = findViewById<RadioButton>(R.id.choice42) //"Yes - about avoiding pregnancy"
        val choice43 = findViewById<RadioButton>(R.id.choice43) //"No - but I plan to"
        val choice44 = findViewById<RadioButton>(R.id.choice44) //"No - and I'm not sure if I need to"

        // 5. Question5 : If you were to become pregnant right now, how would you feel?
        val choices5 = findViewById<RadioGroup>(R.id.choices5)
        val choice51 = findViewById<RadioButton>(R.id.choice51) //"Excited and ready"
        val choice52 = findViewById<RadioButton>(R.id.choice52) //"Okay but not ideal"
        val choice53 = findViewById<RadioButton>(R.id.choice53) //"Worried or unprepared"
        val choice54 = findViewById<RadioButton>(R.id.choice54) //"Devastated - I really want to avoid it"

        // 6. Question6 : When do you ideally want  to have children
        val choices6 = findViewById<RadioGroup>(R.id.choices6)
        val choice61 = findViewById<RadioButton>(R.id.choice61) //"As soon as possible"
        val choice62 = findViewById<RadioButton>(R.id.choice62) //"Within 1-2 years"
        val choice63 = findViewById<RadioButton>(R.id.choice63) //"After 3+ years"
        val choice64 = findViewById<RadioButton>(R.id.choice64) //"I don't want children"
        val choice65 = findViewById<RadioButton>(R.id.choice65) //"I'm unsure"

        // 7. Question7 : Does your partner (if any) share your current reproductive goals?
        val choices7 = findViewById<RadioGroup>(R.id.choices7)
        val choice71 = findViewById<RadioButton>(R.id.choice71) //"Yes, we are aligned"
        val choice72 = findViewById<RadioButton>(R.id.choice72) //"Somewhat, we've dicussed but not fully aligned"
        val choice73 = findViewById<RadioButton>(R.id.choice73) //"No, we have different goals"
        val choice74 = findViewById<RadioButton>(R.id.choice74) //"I don't have a partner"

        //Finalize Button - Will determine category and go to CategoryFinal
        val finalizeBt = findViewById<Button>(R.id.finalizeBt)

        finalizeBt.setOnClickListener {
            val selected1 = choices1.checkedRadioButtonId
            val selected2 = choices2.checkedRadioButtonId
            val selected3 = choices3.checkedRadioButtonId
            val selected4 = choices4.checkedRadioButtonId
            val selected5 = choices5.checkedRadioButtonId
            val selected6 = choices6.checkedRadioButtonId
            val selected7 = choices7.checkedRadioButtonId

            val scoreMap = mutableMapOf(
                "Preventing Pregnancy" to 0,
                "Planning for Pregnancy" to 0,
                "Exploring Options" to 0
            )

            // Sample scoring system (you can refine it)
            if (selected1 == R.id.choice13 || selected1 == R.id.choice14) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1
            if (selected1 == R.id.choice11 || selected1 == R.id.choice12) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1
            if (selected1 == R.id.choice15) scoreMap["Exploring Options"] = scoreMap["Exploring Options"]!! + 1

            if (selected2 == R.id.choice21 || selected2 == R.id.choice23) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1
            if (selected2 == R.id.choice22 || selected2 == R.id.choice24) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1

            if (selected3 == R.id.choice31 || selected3 == R.id.choice32 || selected3 == R.id.choice33 || selected3 == R.id.choice34) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1
            if (selected3 == R.id.choice35) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1

            if (selected4 == R.id.choice41) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1
            if (selected4 == R.id.choice42) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1
            if (selected4 == R.id.choice43 || selected4 == R.id.choice44) scoreMap["Exploring Options"] = scoreMap["Exploring Options"]!! + 1

            if (selected5 == R.id.choice53 || selected5 == R.id.choice54) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1
            if (selected5 == R.id.choice52) scoreMap["Exploring Options"] = scoreMap["Exploring Options"]!! + 1
            if (selected5 == R.id.choice51) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1

            if (selected6 == R.id.choice61 || selected6 == R.id.choice62) scoreMap["Planning for Pregnancy"] = scoreMap["Planning for Pregnancy"]!! + 1
            if (selected6 == R.id.choice63 || selected6 == R.id.choice65) scoreMap["Exploring Options"] = scoreMap["Exploring Options"]!! + 1
            if (selected6 == R.id.choice64) scoreMap["Preventing Pregnancy"] = scoreMap["Preventing Pregnancy"]!! + 1

            val sortedCategories = scoreMap.toList().sortedByDescending { (_, value) -> value }.map { it.first }

            val intent = Intent(this, CategoryFinal::class.java)
            intent.putExtra("chosen", sortedCategories[0])
            intent.putExtra("second", sortedCategories[1])
            intent.putExtra("third", sortedCategories[2])
            startActivity(intent)
        }

    }
}