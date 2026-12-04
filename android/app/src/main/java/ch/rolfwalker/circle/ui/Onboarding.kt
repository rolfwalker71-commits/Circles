package ch.rolfwalker.circle.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.R
import kotlinx.coroutines.launch

private data class Page(val picture: Int, val title: String, val text: String)

private val pages = listOf(
    Page(R.drawable.art_welcome, "Eure Familie im Blick", "Circle zeigt euch auf einer Karte, wo die anderen sind – nur den Menschen in eurem Kreis."),
    Page(R.drawable.art_places, "Orte, die euch wichtig sind", "Speichert Zuhause, Arbeit und mehr als Favoriten. So seht ihr auf einen Blick, wer wo ist."),
    Page(R.drawable.art_privacy, "Eure Daten bleiben bei euch", "Die Standorte liegen auf eurem eigenen Server und werden nach einer festen Zeit gelöscht."),
)

/** Illustration on a soft card; keeps its own light background in dark mode. */
@Composable
fun Illustration(picture: Int, modifier: Modifier = Modifier) {
    Image(
        painterResource(picture),
        contentDescription = null,
        modifier = modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(MaterialTheme.shapes.extraLarge),
        contentScale = ContentScale.Crop,
    )
}

@Composable
fun Onboarding(onDone: () -> Unit) {
    val state = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = state.currentPage == pages.lastIndex
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
            if (!last) TextButton(onClick = onDone) { Text("Überspringen") }
        }
        HorizontalPager(state, Modifier.weight(1f)) { index ->
            val page = pages[index]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                Illustration(page.picture, Modifier.widthIn(max = 460.dp))
                Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(
                    page.text,
                    Modifier.widthIn(max = 460.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Row(
            Modifier.padding(16.dp).semantics { contentDescription = "Seite ${state.currentPage + 1} von ${pages.size}" },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(pages.size) {
                Box(
                    Modifier.size(width = if (it == state.currentPage) 24.dp else 8.dp, height = 8.dp).background(
                        if (it == state.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        CircleShape,
                    ),
                )
            }
        }
        Button(
            onClick = { if (last) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } },
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 20.dp).height(52.dp),
        ) { Text(if (last) "Los geht’s" else "Weiter") }
    }
}
