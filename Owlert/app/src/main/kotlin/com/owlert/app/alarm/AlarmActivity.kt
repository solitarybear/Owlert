package com.owlert.app.alarm

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.owlert.app.ui.theme.OwlertTheme

/** Full-screen alert shown over the lock screen when an emergency reply arrives. */
class AlarmActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setShowWhenLocked(true)
    setTurnScreenOn(true)

    val number = intent.getStringExtra(EmergencyAlarm.EXTRA_NUMBER).orEmpty()
    if (intent.action == ACTION_CALL_BACK) {
      callBack(number)
      return
    }

    setContent {
      OwlertTheme(darkTheme = true) {
        Column(
          modifier = Modifier.fillMaxSize().background(Color(0xFF7A0010)).padding(32.dp),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text("EMERGENCY", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black)
          Spacer(Modifier.height(12.dp))
          Text(
            "$number replied with your emergency keyword.\nTheir calls will ring through now.",
            color = Color.White,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(40.dp))
          Button(
            onClick = { callBack(number) },
            modifier = Modifier.fillMaxWidth().height(64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF7A0010)),
          ) {
            Text("Call $number back", fontSize = 20.sp, fontWeight = FontWeight.Bold)
          }
          Spacer(Modifier.height(16.dp))
          OutlinedButton(
            onClick = {
              EmergencyAlarm.stop(this@AlarmActivity)
              finish()
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
          ) {
            Text("Stop alarm", color = Color.White, fontSize = 18.sp)
          }
        }
      }
    }
  }

  private fun callBack(number: String) {
    EmergencyAlarm.stop(this)
    if (number.isNotBlank()) {
      runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) }
    }
    finish()
  }

  companion object {
    const val ACTION_CALL_BACK = "com.owlert.app.CALL_BACK"
  }
}
