// MusicGames.kt
// Fork feature: a small hub of games played with the songs in your own library.
// 1 lucky wheel, 5 mystery box, 6 card draw (RandomSongGames.kt), 2 guess the artist, 3 which song is longer, 4 listen and guess the title.

package com.mochyy.mochymusic.ui.screens.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Song

private const val MinSongsForQuiz = 4

/** one quiz question: the text shown, the answers to pick from, which answer is right, and something to run when it appears */
private class Question(
    val prompt: String,
    val options: List<String>,
    val answer: Int,
    val onShow: (() -> Unit)? = null,
)

@Composable
fun MusicGamesDialog(
    songs: List<Song>,
    onPlay: (Song) -> Unit,
    onPlayClip: (Song, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var game by remember { mutableIntStateOf(0) }
    when (game) {
        1 -> SongGameDialog(game = GameWheel, songs = songs, onPlay = onPlay, onDismiss = { game = 0 })
        5 -> SongGameDialog(game = GameBoxes, songs = songs, onPlay = onPlay, onDismiss = { game = 0 })
        6 -> SongGameDialog(game = GameCards, songs = songs, onPlay = onPlay, onDismiss = { game = 0 })
        2 -> QuizDialog(
            title = stringResource(R.string.game_artist_question),
            build = { artistQuestion(songs) },
            onBack = { game = 0 },
        )
        3 -> QuizDialog(
            title = stringResource(R.string.game_longer_question),
            build = { longerQuestion(songs) },
            onBack = { game = 0 },
        )
        4 -> QuizDialog(
            title = stringResource(R.string.game_listen_question),
            build = { listenQuestion(songs, onPlayClip) },
            onBack = { game = 0 },
        )
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = stringResource(R.string.games_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GameRow(stringResource(R.string.game_wheel_name), enabled = songs.isNotEmpty()) { game = 1 }
                    GameRow(stringResource(R.string.game_box_name), enabled = songs.isNotEmpty()) { game = 5 }
                    GameRow(stringResource(R.string.game_cards_name), enabled = songs.isNotEmpty()) { game = 6 }
                    GameRow(stringResource(R.string.game_artist), enabled = songs.size >= MinSongsForQuiz) { game = 2 }
                    GameRow(stringResource(R.string.game_longer), enabled = songs.size >= MinSongsForQuiz) { game = 3 }
                    GameRow(stringResource(R.string.game_listen), enabled = songs.size >= MinSongsForQuiz) { game = 4 }
                    if (songs.size < MinSongsForQuiz) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = stringResource(R.string.games_need_songs), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.random_game_close)) }
            },
        )
    }
}

@Composable
private fun GameRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(modifier = Modifier.height(6.dp))
}

@Composable
private fun QuizDialog(title: String, build: () -> Question?, onBack: () -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val question = remember(round) { build() }

    // a question can start something when it appears, the listening game plays its clip here
    LaunchedEffect(question) { question?.onShow?.invoke() }

    val asked = round + if (picked != null) 1 else 0

    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(text = title) },
        text = {
            Column {
                if (question == null) {
                    Text(text = stringResource(R.string.games_need_songs))
                } else {
                    if (question.prompt.isNotBlank()) {
                        Text(
                            text = question.prompt,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    question.options.forEachIndexed { index, option ->
                        val mark = when {
                            picked == null -> ""
                            index == question.answer -> "✓ "
                            index == picked -> "✗ "
                            else -> ""
                        }
                        OutlinedButton(
                            onClick = {
                                if (picked == null) {
                                    picked = index
                                    if (index == question.answer) score++
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = mark + option, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.games_score, score, asked),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = picked != null,
                onClick = {
                    picked = null
                    round++
                },
            ) { Text(text = stringResource(R.string.games_next)) }
        },
        dismissButton = {
            TextButton(onClick = onBack) { Text(text = stringResource(R.string.games_back)) }
        },
    )
}

// shows a title, the player picks who sings it from four artists taken from the library
private fun artistQuestion(songs: List<Song>): Question? {
    val usable = songs.filter { it.artists.isNotEmpty() && it.song.title.isNotBlank() }
    val song = usable.randomOrNull() ?: return null
    val answer = song.artists.first().name
    val others = usable.map { it.artists.first().name }.distinct().filter { it != answer }.shuffled().take(3)
    if (others.size < 3) return null
    val options = (others + answer).shuffled()
    return Question(song.song.title, options, options.indexOf(answer))
}

// two songs, the player picks the longer one
private fun longerQuestion(songs: List<Song>): Question? {
    val pool = songs.filter { it.song.duration > 0 && it.song.title.isNotBlank() }
    repeat(30) {
        val a = pool.randomOrNull() ?: return null
        val b = pool.random()
        if (a.id != b.id && a.song.duration != b.song.duration && a.song.title != b.song.title) {
            val options = listOf(a.song.title, b.song.title)
            return Question("", options, if (a.song.duration > b.song.duration) 0 else 1)
        }
    }
    return null
}

// plays a song from a third of the way in and the player picks its title from four
private fun listenQuestion(songs: List<Song>, onPlayClip: (Song, Long) -> Unit): Question? {
    val pool = songs.filter { it.song.duration > 0 && it.song.title.isNotBlank() }
    val song = pool.randomOrNull() ?: return null
    val others = pool.map { it.song.title }.distinct().filter { it != song.song.title }.shuffled().take(3)
    if (others.size < 3) return null
    val options = (others + song.song.title).shuffled()
    return Question("", options, options.indexOf(song.song.title)) {
        onPlayClip(song, song.song.duration * 1000L / 3)
    }
}
