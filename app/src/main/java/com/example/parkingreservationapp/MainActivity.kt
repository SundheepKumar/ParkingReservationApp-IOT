package com.example.parkingreservationapp

import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.database.*

class MainActivity : AppCompatActivity() {
    private lateinit var database: DatabaseReference
    private lateinit var slotButtons: List<Button>
    private lateinit var timerText: TextView

    private val slotIds = listOf("1", "2", "3", "4")
    private val activeTimers = mutableMapOf<String, CountDownTimer>()
    private val currentUser = "androidUser" // mock user ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        database = FirebaseDatabase.getInstance().reference

        slotButtons = listOf(
            findViewById(R.id.slot1),
            findViewById(R.id.slot2),
            findViewById(R.id.slot3),
            findViewById(R.id.slot4)
        )

        timerText = findViewById(R.id.timerText)

        for (i in slotButtons.indices) {
            slotButtons[i].setOnClickListener { onSlotClicked(i) }
        }

        setupSlotListeners()
    }

    private fun setupSlotListeners() {
        for (i in slotIds.indices) {
            val slotRef = database.child("parkingSystem").child("slots").child(slotIds[i])
            slotRef.addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val status = snapshot.child("status").getValue(String::class.java) ?: "free"
                    val booked = snapshot.child("booked").getValue(Boolean::class.java) ?: false
                    val user = snapshot.child("user").getValue(String::class.java) ?: "guest"
                    updateSlotButton(i, status, booked, user)
                }

                override fun onCancelled(error: DatabaseError) {}
            })
        }
    }

    private fun updateSlotButton(index: Int, status: String, booked: Boolean, user: String) {
        val btn = slotButtons[index]
        when (status) {
            "booked" -> {
                btn.text = "Slot ${index + 1}\nBooked"
                btn.setBackgroundColor(Color.parseColor("#FFD600"))
                btn.isEnabled = (user == currentUser) // only allow cancel by same user
            }
            "occupied" -> {
                btn.text = "Slot ${index + 1}\nOccupied"
                btn.setBackgroundColor(Color.parseColor("#D32F2F"))
                btn.isEnabled = false
                stopTimer(slotIds[index])
            }
            else -> { // "free"
                btn.text = "Slot ${index + 1}\nFree"
                btn.setBackgroundColor(Color.parseColor("#388E3C"))
                btn.isEnabled = (index < 4) // only slots 1 & 2 available
                stopTimer(slotIds[index])
            }
        }
        if (index >= 4) {
            btn.isEnabled = false
            btn.setBackgroundColor(Color.LTGRAY)
            btn.text = "Slot ${index + 1}\n(N/A)"
        }
    }

    private fun onSlotClicked(index: Int) {
        val slotRef = database.child("parkingSystem").child("slots").child(slotIds[index])
        slotRef.child("status").get().addOnSuccessListener { snap ->
            val status = snap.getValue(String::class.java)
            when (status) {
                "free" -> checkUserBooking { alreadyBooked ->
                    if (alreadyBooked) {
                        Toast.makeText(this, "You already have a booking!", Toast.LENGTH_SHORT).show()
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("Book Slot ${index + 1}?")
                            .setMessage("Do you want to book Slot ${index + 1}?")
                            .setPositiveButton("Yes") { _, _ -> bookSlot(index) }
                            .setNegativeButton("No", null)
                            .show()
                    }
                }
                "booked" -> {
                    slotRef.child("user").get().addOnSuccessListener { userSnap ->
                        val user = userSnap.getValue(String::class.java)
                        if (user == currentUser) {
                            AlertDialog.Builder(this)
                                .setTitle("Unreserve Slot ${index + 1}?")
                                .setMessage("Do you want to cancel booking for Slot ${index + 1}?")
                                .setPositiveButton("Yes") { _, _ -> unreserveSlot(index) }
                                .setNegativeButton("No", null)
                                .show()
                        } else {
                            Toast.makeText(this, "Slot ${index + 1} is booked by another user.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                else -> Toast.makeText(this, "Slot ${index + 1} cannot be booked.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun checkUserBooking(callback: (Boolean) -> Unit) {
        val slotsRef = database.child("parkingSystem").child("slots")
        slotsRef.get().addOnSuccessListener { snapshot ->
            var alreadyBooked = false
            for (slot in snapshot.children) {
                val user = slot.child("user").getValue(String::class.java)
                val status = slot.child("status").getValue(String::class.java)
                if (user == currentUser && status == "booked") {
                    alreadyBooked = true
                    break
                }
            }
            callback(alreadyBooked)
        }
    }

    private fun bookSlot(index: Int) {
        val slotRef = database.child("parkingSystem").child("slots").child(slotIds[index])
        slotRef.child("status").setValue("booked")
        slotRef.child("booked").setValue(true)
        slotRef.child("user").setValue(currentUser)
        slotRef.child("lastUpdated").setValue(System.currentTimeMillis())
        Toast.makeText(this, "Slot ${index + 1} booked!", Toast.LENGTH_SHORT).show()

        startTimer(slotIds[index], index)
    }

    private fun unreserveSlot(index: Int) {
        val slotRef = database.child("parkingSystem").child("slots").child(slotIds[index])
        slotRef.child("status").setValue("free")
        slotRef.child("booked").setValue(false)
        slotRef.child("user").setValue("guest") // no empty values
        slotRef.child("lastUpdated").setValue(System.currentTimeMillis())
        Toast.makeText(this, "Slot ${index + 1} unreserved!", Toast.LENGTH_SHORT).show()

        stopTimer(slotIds[index])
    }

    private fun startTimer(slotId: String, index: Int) {
        stopTimer(slotId) // prevent duplicate timers
        timerText.visibility = TextView.VISIBLE
        val timer = object : CountDownTimer(30_000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val seconds = millisUntilFinished / 1000
                timerText.text = "Slot ${index + 1}: $seconds s left"
            }

            override fun onFinish() {
                unreserveSlot(index)
                timerText.text = ""
                timerText.visibility = TextView.GONE
            }
        }
        timer.start()
        activeTimers[slotId] = timer
    }

    private fun stopTimer(slotId: String) {
        activeTimers[slotId]?.cancel()
        activeTimers.remove(slotId)
        timerText.text = ""
        timerText.visibility = TextView.GONE
    }
}
