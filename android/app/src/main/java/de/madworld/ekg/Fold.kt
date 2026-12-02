// MadWorld EKG (Android) - zuklappbare Karte: geschlossen nur Titel und eine Kurzzeile, ein Tipp klappt sie auf.
package de.madworld.ekg

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Fold(title: String, summary: String = "", content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Card2 {
        Column(Modifier.fillMaxWidth().clickable { open = !open }) {
            Text((if (open) "▾  " else "▸  ") + tr(title), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (!open && summary.isNotEmpty()) Text(summary, color = MUT, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
        }
        if (open) content()
    }
}
