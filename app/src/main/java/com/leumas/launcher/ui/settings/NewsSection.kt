package com.leumas.launcher.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.leumas.launcher.data.news.NewsTopic
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.Pill

@Composable
internal fun NewsSection(state: HomeState, vm: LauncherViewModel) = Section(
    "News", "Swipe right from home. Stories open in reading mode, without adverts. What you read is remembered only on this phone, to choose what comes first.",
) {
    val s = state.settings
    Toggle("News page", "To the left of home. The top banner has its own switch, above.", s.newsOn) { on -> vm.saveSettings { it.copy(newsOn = on) } }
    if (!s.newsOn) return@Section
    Text("Sections", style = MaterialTheme.typography.titleSmall)
    Pills {
        NewsTopic.entries.forEach { t ->
            val on = t in s.newsTopics
            Pill(t.label, selected = on) { vm.saveSettings { it.copy(newsTopics = if (on) it.newsTopics - t else it.newsTopics + t) } }
        }
    }
    Text("Follow anything", style = MaterialTheme.typography.titleSmall)
    var subject by remember { mutableStateOf("") }
    fun follow() { if (subject.isNotBlank()) { val words = subject.trim(); vm.saveSettings { it.copy(newsSubjects = it.newsSubjects.filterNot { w -> w.equals(words, true) } + words) }; subject = "" } }
    GlassField(subject, { subject = it }, "A person, place, show or team", onDone = ::follow)
    if (subject.isNotBlank()) Pill("Follow", selected = true) { follow() }
    if (s.newsSubjects.isNotEmpty()) Pills { s.newsSubjects.forEach { w -> Pill(w, icon = Icons.Rounded.Close) { vm.saveSettings { it.copy(newsSubjects = it.newsSubjects - w) } } } }
    Toggle("Follow my teams", "The teams you've chosen, under My teams.", s.newsTeams) { on -> vm.saveSettings { it.copy(newsTeams = on) } }
    Note("Anything followed is searched for by name on Bing News.")
    Text("Add a website", style = MaterialTheme.typography.titleSmall)
    var site by remember { mutableStateOf("") }
    fun add() { if (site.isNotBlank()) vm.addNewsSite(site) { site = "" } }
    GlassField(site, { site = it }, "Its address, such as example.com", link = true, onDone = ::add)
    if (site.isNotBlank()) Pill("Add", selected = true) { add() }
    if (s.newsSites.isNotEmpty()) Pills { s.newsSites.forEach { w -> Pill(w.name, icon = Icons.Rounded.Close) { vm.saveSettings { it.copy(newsSites = it.newsSites - w) } } } }
    if (s.newsHidden.isNotEmpty()) {
        Text("Hidden papers. Tap to bring one back", style = MaterialTheme.typography.titleSmall)
        Pills { s.newsHidden.sorted().forEach { w -> Pill(w, icon = Icons.Rounded.Close) { vm.saveSettings { it.copy(newsHidden = it.newsHidden - w) } } } }
    }
    Pill("Forget what I've read") { vm.forgetNews() }
}
