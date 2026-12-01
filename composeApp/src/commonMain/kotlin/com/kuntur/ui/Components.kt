package com.kuntur.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuntur.core.countryFlag
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@Composable
fun BodyMuted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            BodyMuted(desc)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun FlagBadge(code: String, size: Int = 44) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(size.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(countryFlag(code), fontSize = (size * 0.5).sp)
        }
    }
}

@Composable
fun GlobeBadge(size: Int = 44) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(size.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            NavIcon(NavKind.Globe, Palette.Cyan, Modifier.size((size * 0.55).dp))
        }
    }
}

@Composable
fun StatusDot(color: Color, size: Int = 10) {
    Canvas(Modifier.size(size.dp)) { drawCircle(color) }
}

fun fmt1(d: Double): String {
    val v = (d * 10).roundToInt() / 10.0
    return v.toString()
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    fun two(n: Long) = if (n < 10) "0$n" else "$n"
    return "${two(h)}:${two(m)}:${two(sec)}"
}

// ---------- iconos de navegación dibujados a mano (sin dependencias) ----------

enum class NavKind { Home, Globe, Share, Gear, Shield, Lock }

@Composable
fun NavIcon(kind: NavKind, tint: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            NavKind.Home -> {
                val p = Path().apply {
                    moveTo(w * .5f, h * .12f); lineTo(w * .92f, h * .48f); lineTo(w * .8f, h * .48f)
                    lineTo(w * .8f, h * .88f); lineTo(w * .2f, h * .88f); lineTo(w * .2f, h * .48f)
                    lineTo(w * .08f, h * .48f); close()
                }
                drawPath(p, tint, style = stroke)
            }
            NavKind.Globe -> {
                drawCircle(tint, radius = w * .42f, style = stroke)
                drawOval(tint, topLeft = Offset(w * .3f, h * .08f), size = Size(w * .4f, h * .84f), style = stroke)
                drawLine(tint, Offset(w * .08f, h * .5f), Offset(w * .92f, h * .5f), strokeWidth = 2.dp.toPx())
            }
            NavKind.Share -> {
                val a = Offset(w * .25f, h * .5f)
                val b = Offset(w * .75f, h * .22f)
                val c2 = Offset(w * .75f, h * .78f)
                drawLine(tint, a, b, strokeWidth = 2.dp.toPx())
                drawLine(tint, a, c2, strokeWidth = 2.dp.toPx())
                drawCircle(tint, radius = w * .12f, center = a, style = stroke)
                drawCircle(tint, radius = w * .12f, center = b, style = stroke)
                drawCircle(tint, radius = w * .12f, center = c2, style = stroke)
            }
            NavKind.Gear -> {
                drawCircle(tint, radius = w * .16f, style = stroke)
                for (i in 0 until 8) {
                    val a = i * (kotlin.math.PI / 4)
                    val c = cos(a).toFloat()
                    val s = sin(a).toFloat()
                    drawLine(
                        tint,
                        Offset(w * .5f + c * w * .27f, h * .5f + s * h * .27f),
                        Offset(w * .5f + c * w * .42f, h * .5f + s * h * .42f),
                        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
            }
            NavKind.Shield -> {
                val p = Path().apply {
                    moveTo(w * .5f, h * .08f); lineTo(w * .88f, h * .22f); lineTo(w * .88f, h * .5f)
                    cubicTo(w * .88f, h * .75f, w * .7f, h * .87f, w * .5f, h * .94f)
                    cubicTo(w * .3f, h * .87f, w * .12f, h * .75f, w * .12f, h * .5f)
                    lineTo(w * .12f, h * .22f); close()
                }
                drawPath(p, tint, style = stroke)
            }
            NavKind.Lock -> {
                drawRoundRect(tint, topLeft = Offset(w * .2f, h * .45f), size = Size(w * .6f, h * .45f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = stroke)
                val p = Path().apply {
                    moveTo(w * .32f, h * .45f); lineTo(w * .32f, h * .32f)
                    cubicTo(w * .32f, h * .08f, w * .68f, h * .08f, w * .68f, h * .32f)
                    lineTo(w * .68f, h * .45f)
                }
                drawPath(p, tint, style = stroke)
            }
        }
    }
}

// ---------- piezas para una interfaz más clara ----------

/** Sección que se abre y se cierra: así lo técnico no estorba a quien no lo necesita. */
@Composable
fun Collapsible(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Panel {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (subtitle != null) BodyMuted(subtitle)
            }
            Text(if (open) "Ocultar" else "Ver", color = Palette.Cyan, fontWeight = FontWeight.SemiBold)
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

/** Un paso numerado que se marca con visto al cumplirse. */
@Composable
fun StepRow(number: Int, done: Boolean, title: String, subtitle: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (done) Palette.Green else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Canvas(Modifier.size(16.dp)) {
                    val w = size.width
                    val h = size.height
                    val st = 2.5.dp.toPx()
                    drawLine(Color.White, Offset(w * .15f, h * .55f), Offset(w * .4f, h * .8f), strokeWidth = st, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(w * .4f, h * .8f), Offset(w * .88f, h * .2f), strokeWidth = st, cap = StrokeCap.Round)
                }
            } else {
                Text("$number", fontWeight = FontWeight.Bold, color = Palette.Muted)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            BodyMuted(subtitle)
        }
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

/** Calidad en palabras, en vez de milisegundos y megabits. */
fun qualityLabel(score: Double): String = when {
    score >= 0.7 -> "Excelente"
    score >= 0.5 -> "Buena"
    else -> "Regular"
}

@Composable
fun QualityChip(score: Double) {
    val color = when {
        score >= 0.7 -> Palette.Green
        score >= 0.5 -> Palette.Cyan
        else -> Palette.Yellow
    }
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.16f)) {
        Text(
            qualityLabel(score),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** Dato grande con su etiqueta, para lo que hay que escribir en otro dispositivo. */
@Composable
fun BigValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.titleMedium, color = Palette.Cyan, fontWeight = FontWeight.Bold)
    }
}
