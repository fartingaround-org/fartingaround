package org.fartingaround.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.fartingaround.app.R
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The stamp on a story is who gets to see it, as on the site: gold for
 * everyone, pale blue for members, and only an outline while it has none.
 * [said] is for a screen reader; null when the words beside it already say it.
 */
@Composable
fun StampMark(kind: String, width: Dp, modifier: Modifier = Modifier, outline: Color = LocalCaptureColors.current.pencil, said: String? = null) {
	val c = LocalCaptureColors.current
	val box = modifier.width(width).aspectRatio(84f / 104f).clearAndSetSemantics { if (said != null) contentDescription = said }
	if (kind == Stamp.NONE) {
		Canvas(box) {
			val w = size.width * 0.025f
			drawRoundRect(outline, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), CornerRadius(w), style = Stroke(w.coerceAtLeast(1f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 3))), alpha = 0.7f)
		}
		return
	}
	val edge = if (c.isAstro) c.pencilSoft else Color(0xFFFBF7EC)
	val face = if (kind == Stamp.EVERYONE) c.stamp else c.sky
	Box(box, contentAlignment = Alignment.TopCenter) {
		Canvas(Modifier.fillMaxSize()) {
			// The perforations are bitten out of the edge.
			val sheet = Path().apply { addRect(Rect(Offset.Zero, size)) }
			val holes = Path()
			val r = size.width * 0.038f
			val nx = 9; val ny = 11
			for (i in 0..nx) { val x = size.width * i / nx; holes.addOval(Rect(Offset(x, 0f), r)); holes.addOval(Rect(Offset(x, size.height), r)) }
			for (i in 0..ny) { val y = size.height * i / ny; holes.addOval(Rect(Offset(0f, y), r)); holes.addOval(Rect(Offset(size.width, y), r)) }
			drawPath(Path.combine(PathOperation.Difference, sheet, holes), edge)
			val m = size.width * 0.095f
			drawRect(face, Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m))
		}
		// The launcher picture keeps a wide margin for the phone to cut into: bring it up to the stamp's own edge.
		Box(Modifier.padding(top = width * 0.11f).size(width * 0.78f, width * (if (width >= 48.dp) 0.8f else 0.96f)).clipToBounds(), contentAlignment = Alignment.Center) {
			Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.fillMaxSize().scale(1.75f), colorFilter = imageFilter())
		}
		if (width >= 48.dp) {
			Text(
				if (kind == Stamp.EVERYONE) "EVERYONE" else "MEMBERS",
				style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = (width.value * 0.112f).sp, letterSpacing = 0.06.em, color = Color(0xFF1B1A16)),
				maxLines = 1, softWrap = false,
				modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = width * 0.13f)
			)
		}
	}
}

private val MARK_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

/** The postmark that lands once a story is really out. */
@Composable
fun Postmark(date: String, width: Dp, color: Color, modifier: Modifier = Modifier) {
	val day = remember(date) { runCatching { LocalDate.parse(date.take(10)) }.getOrNull() }
	Box(modifier.width(width * 1.7f).aspectRatio(1.7f).clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
		Canvas(Modifier.fillMaxSize()) {
			rotate(-9f) {
				val r = size.height / 2
				val s = Stroke(r * 0.045f)
				drawCircle(color, r * 0.94f, Offset(r, r), style = s)
				drawCircle(color, r * 0.66f, Offset(r, r), style = s)
				for (i in -2..2) {
					val y = r + i * r * 0.3f
					val path = Path().apply {
						moveTo(r * 2f, y)
						var x = r * 2f
						while (x < size.width) { quadraticTo(x + r * 0.14f, y - r * 0.12f, x + r * 0.28f, y); quadraticTo(x + r * 0.42f, y + r * 0.12f, x + r * 0.56f, y); x += r * 0.56f }
					}
					drawPath(path, color, style = s)
				}
			}
		}
		Text(
			(day?.format(MARK_DAY)?.uppercase() ?: "") + "\n" + (day?.year ?: ""),
			style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = (width.value * 0.13f).sp, lineHeight = (width.value * 0.16f).sp, textAlign = TextAlign.Center, color = color),
			modifier = Modifier.width(width)
		)
	}
}

/**
 * The logo's fireworks, going off once. The system's "remove animations"
 * setting makes this jump to its end, which is an empty sky.
 */
@Composable
fun Fireworks(modifier: Modifier = Modifier) {
	val c = LocalCaptureColors.current
	val t = remember { Animatable(0f) }
	LaunchedEffect(Unit) { t.animateTo(1f, tween(1900, easing = LinearOutSlowInEasing)) }
	val colors = listOf(c.wax, c.stamp, c.sky, c.onDesk)
	val bursts = remember {
		val r = Random(7)
		List(4) { b -> Triple(Offset(0.16f + 0.23f * b, 0.3f + r.nextFloat() * 0.3f), b * 0.11f, List(16) { i -> (i / 16f * 2 * PI.toFloat() + r.nextFloat() * 0.2f) to (0.7f + r.nextFloat() * 0.5f) }) }
	}
	Canvas(modifier.fillMaxWidth()) {
		bursts.forEachIndexed { b, (at, delay, rays) ->
			val p = ((t.value - delay) / (1f - 0.35f)).coerceIn(0f, 1f)
			if (p <= 0f || p >= 1f) return@forEachIndexed
			val centre = Offset(size.width * at.x, size.height * at.y)
			rays.forEach { (angle, reach) ->
				val d = size.width * 0.2f * reach
				val from = centre + Offset(cos(angle), sin(angle)) * (d * p * 0.62f) + Offset(0f, d * 0.35f * p * p)
				val to = centre + Offset(cos(angle), sin(angle)) * (d * p) + Offset(0f, d * 0.4f * p * p)
				drawLine(colors[(b + (angle * 3).toInt()) % colors.size], from, to, strokeWidth = size.width * 0.008f, alpha = (1f - p * p))
			}
		}
	}
}
