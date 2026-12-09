package com.lillystone.under30.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.Wiki

@Composable
fun rememberWiki(d: Deal): Wiki? {
    val repo = Repo.get(LocalContext.current)
    val w by produceState<Wiki?>(initialValue = null, d.city) { value = repo.wiki(d.city, d.country) }
    return w
}

/** Destination photo from Wikipedia over the illustrated postcard, with a dark fade at the bottom. */
@Composable
fun DealPhoto(d: Deal, wiki: Wiki?, modifier: Modifier = Modifier, scrim: Boolean = true) {
    Box(modifier) {
        Postcard(d.scene, d.hue, Modifier.fillMaxSize())
        wiki?.image?.let { url ->
            AsyncImage(model = url, contentDescription = d.city, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (scrim) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)),
                ),
            )
        }
    }
}

@Composable
fun PricePill(price: Double, modifier: Modifier = Modifier, big: Boolean = false) {
    Box(
        modifier.background(Runway, RoundedCornerShape(if (big) 16.dp else 12.dp))
            .padding(horizontal = if (big) 16.dp else 12.dp, vertical = if (big) 6.dp else 4.dp),
    ) {
        Text(money(price), color = Ink, style = PriceStyle.copy(fontSize = if (big) 40.sp else 24.sp))
    }
}

@Composable
fun NewStamp(modifier: Modifier = Modifier) {
    Text(
        "NEW",
        modifier = modifier.rotate(-4f).border(2.dp, Stamp, RoundedCornerShape(6.dp)).background(Color.White, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        color = Stamp,
        style = TextStyle(fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 1.sp),
    )
}

@Composable
fun InfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.width(118.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
fun Stat(value: String, label: String, color: Color = Ink) {
    Column {
        Text(value, color = color, style = PriceStyle.copy(fontSize = 26.sp))
        Text(label, color = color.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Gap(h: Int) = Spacer(Modifier.padding(top = h.dp))
