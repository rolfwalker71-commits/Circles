package ch.rolfwalker.circle.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.ui.CircleTheme
import ch.rolfwalker.circle.ui.PersonBadge
import kotlinx.coroutines.launch

/** Asks which person a new (or reconfigured) person widget shows. */
class PersonConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        // Leaving without a choice removes the widget again.
        setResult(RESULT_CANCELED, result)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()

        setContent {
            CircleTheme {
                var members by remember { mutableStateOf<List<Member>?>(null) }
                var message by remember { mutableStateOf("Lädt …") }
                LaunchedEffect(Unit) {
                    val account = circle.session.account.value
                    if (account == null) {
                        message = "Bitte zuerst in Circle anmelden."
                        return@LaunchedEffect
                    }
                    runCatching { Api.circle(account) }
                        .onSuccess {
                            Widgets.publish(applicationContext, it)
                            members = it.members
                        }
                        .onFailure { message = "Server nicht erreichbar" }
                }
                Surface(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.safeDrawingPadding()) {
                        item { Text("Wen soll das Widget zeigen?", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge) }
                        val list = members
                        if (list == null) {
                            item { Text(message, Modifier.padding(16.dp)) }
                        } else {
                            items(list, key = { it.id }) { member ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        lifecycleScope.launch {
                                            val id = GlanceAppWidgetManager(applicationContext).getGlanceIdBy(widget)
                                            updateAppWidgetState(applicationContext, id) { it[PersonWidget.member] = member.id }
                                            when (AppWidgetManager.getInstance(applicationContext).getAppWidgetInfo(widget)?.provider?.className) {
                                PersonWideWidgetReceiver::class.java.name -> PersonWideWidget().update(applicationContext, id)
                                PersonBigWidgetReceiver::class.java.name -> PersonBigWidget().update(applicationContext, id)
                                else -> PersonWidget().update(applicationContext, id)
                            }
                                            setResult(RESULT_OK, result)
                                            finish()
                                        }
                                    },
                                    leadingContent = { PersonBadge(member) },
                                    headlineContent = { Text(member.name) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
