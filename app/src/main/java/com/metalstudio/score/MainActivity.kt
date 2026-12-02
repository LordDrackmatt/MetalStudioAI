@file:OptIn(kotlin.contracts.ExperimentalContracts::class)
package com.metalstudio.score

import alphaTab.AlphaTabView
import alphaTab.exporter.Gp7Exporter
import alphaTab.model.Duration
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import android.widget.Spinner
import android.widget.ArrayAdapter
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Native Android host for the alphaTab notation and playback engine. */
@OptIn(ExperimentalUnsignedTypes::class)
class MainActivity : ComponentActivity() {
    private lateinit var scoreView: AlphaTabView
    private lateinit var status: TextView
    private lateinit var help: TextView
    private var currentDocumentName: String? = null
    private var pendingGpBytes: ByteArray? = null
    private var visibleTrackIndex = -1
    private var isNewScoreMode = false
    private var isManagedBandMode = false
    private data class ManagedTrack(
        val name: String,
        val shortName: String,
        val instrument: String,
        val tuning: String? = null,
        var pattern: String
    )
    private val managedTracks = mutableListOf<ManagedTrack>()
    private var refreshingManagedTrackPicker = false
    private val authoredNotes = mutableListOf<String>()
    private data class NoteEditSnapshot(
        val track: Int, val staff: Int, val bar: Int, val voice: Int,
        val beat: Int, val note: Int, val fret: Double, val string: Double,
        val duration: Duration, val dots: Double
    )
    private var lastImportedNoteEdit: NoteEditSnapshot? = null

    private val preferences by lazy { getSharedPreferences("metalstudio_score", MODE_PRIVATE) }

    private val saveGpFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val bytes = pendingGpBytes
        pendingGpBytes = null
        if (uri == null || bytes == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "No se pudo crear el archivo" }
                output.write(bytes)
                output.flush()
            }
            status.text = "GUARDADO GP7"
            help.text = uri.lastPathSegment ?: "Archivo Guitar Pro guardado"
            Toast.makeText(this, "Partitura exportada a Guitar Pro 7", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            status.text = "ERROR AL GUARDAR"
            help.text = error.localizedMessage ?: "No se pudo guardar el archivo"
        }
    }

    private val openScore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Some document providers grant a temporary rather than persistable permission.
            }
            importAndLoad(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        scoreView = findViewById(R.id.alphatab_view)
        status = findViewById(R.id.status)
        help = findViewById(R.id.helpText)
        val trackTypes = arrayOf("Guitarra rítmica", "Guitarra solista", "Bajo", "Batería", "Teclados", "Cuerdas")
        findViewById<Spinner>(R.id.newTrackTypeSpinner).adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, trackTypes
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        findViewById<Button>(R.id.newButton).setOnClickListener { createNewScore() }
        findViewById<Button>(R.id.bandTemplateButton).setOnClickListener { createBandTemplate() }
        findViewById<Button>(R.id.addTrackButton).setOnClickListener { addManagedTrack() }
        findViewById<Button>(R.id.removeTrackButton).setOnClickListener { removeManagedTrack() }
        findViewById<Spinner>(R.id.managedTrackSpinner).onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (!refreshingManagedTrackPicker && position in managedTracks.indices) {
                    findViewById<EditText>(R.id.managedPatternInput).setText(managedTracks[position].pattern)
                    help.text = patternHelp(managedTracks[position])
                }
            }
        }
        findViewById<Button>(R.id.applyTrackPatternButton).setOnClickListener { applyManagedTrackPattern() }
        findViewById<Button>(R.id.openButton).setOnClickListener {
            openScore.launch(arrayOf(
                "application/octet-stream", "application/xml", "text/xml", "audio/midi", "*/*"
            ))
        }
        findViewById<Button>(R.id.playButton).setOnClickListener {
            if (scoreView.api.score == null) {
                status.text = "Sin partitura"
                help.text = "Abre un archivo o crea una partitura nueva."
            } else {
                scoreView.api.playPause()
            }
        }
        findViewById<Button>(R.id.stopButton).setOnClickListener { scoreView.api.stop() }
        findViewById<Button>(R.id.saveButton).setOnClickListener { exportGp7() }
        findViewById<Button>(R.id.trackButton).setOnClickListener { showNextTrack() }
        findViewById<Button>(R.id.addNoteButton).setOnClickListener { addAuthoredNote() }
        findViewById<Button>(R.id.addChordButton).setOnClickListener { addAuthoredChord() }
        findViewById<Button>(R.id.addRestButton).setOnClickListener { addAuthoredRest() }
        findViewById<Button>(R.id.undoNoteButton).setOnClickListener { undoAuthoredNote() }
        findViewById<Button>(R.id.clearNotesButton).setOnClickListener { clearAuthoredNotes() }
        findViewById<Button>(R.id.applyScoreSettingsButton).setOnClickListener { applyScoreSettings() }
        findViewById<Button>(R.id.editImportedNoteButton).setOnClickListener { editImportedNote() }

        scoreView.api.scoreLoaded.on { score ->
            runOnUiThread {
                visibleTrackIndex = -1
                lastImportedNoteEdit = null
                scoreView.tracks = score.tracks
                findViewById<Button>(R.id.trackButton).text = "VER PISTAS"
                status.text = "PARTITURA LISTA"
                val title = score.title?.takeIf { it.isNotBlank() } ?: "Sin título"
                help.text = "$title${currentDocumentName?.let { "  ·  $it" } ?: ""}"
            }
        }

        val lastUri = preferences.getString("last_uri", null)
        if (lastUri != null) {
            findViewById<Button>(R.id.reopenButton).isEnabled = true
            findViewById<Button>(R.id.reopenButton).setOnClickListener {
                importAndLoad(Uri.parse(lastUri))
            }
        } else {
            findViewById<Button>(R.id.reopenButton).isEnabled = false
        }
    }


    private fun exportGp7() {
        val score = scoreView.api.score
        if (score == null) {
            status.text = "SIN PARTITURA"
            help.text = "Abre o crea una partitura antes de exportar."
            return
        }
        try {
            val exported = Gp7Exporter().export(score, scoreView.api.settings)
            // alphaTab's Kotlin Uint8Array stores its bytes in the generated `data` property.
            // Reflection keeps this bridge independent of the generated unsigned-array JVM name.
            val raw = exported.javaClass.getMethod("getData").invoke(exported)
            val bytes = when (raw) {
                is ByteArray -> raw
                else -> throw IllegalStateException("No se pudo convertir el resultado del exportador")
            }
            check(bytes.isNotEmpty()) { "El exportador devolvió un archivo vacío" }
            pendingGpBytes = bytes
            val safeTitle = (score.title?.takeIf { it.isNotBlank() } ?: "MetalStudio_Score")
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            saveGpFile.launch("$safeTitle.gp")
            status.text = "PREPARANDO GP7"
            help.text = "Elige dónde guardar el archivo Guitar Pro."
        } catch (error: Exception) {
            status.text = "NO SE PUDO EXPORTAR"
            help.text = error.cause?.localizedMessage ?: error.localizedMessage ?: "Error de exportación"
        }
    }

    /** Cycles through the full score, each individual track, then restores the full score. */
    private fun showNextTrack() {
        val score = scoreView.api.score
        if (score == null || score.tracks.length == 0.0) {
            help.text = "Primero abre una partitura con pistas."
            return
        }

        if (visibleTrackIndex == -1) {
            visibleTrackIndex = 0
            val track = score.tracks[visibleTrackIndex]
            scoreView.tracks = arrayListOf(track)
            findViewById<Button>(R.id.trackButton).text = "SIGUIENTE PISTA"
            help.text = "Pista 1/${score.tracks.length}: ${track.name}"
        } else if (visibleTrackIndex < (score.tracks.length - 1)) {
            visibleTrackIndex += 1
            val track = score.tracks[visibleTrackIndex]
            scoreView.tracks = arrayListOf(track)
            help.text = "Pista ${visibleTrackIndex + 1}/${score.tracks.length}: ${track.name}"
        } else {
            visibleTrackIndex = -1
            scoreView.tracks = score.tracks
            findViewById<Button>(R.id.trackButton).text = "VER PISTAS"
            help.text = "Mostrando todas las pistas de la partitura."
        }
    }

    /** Creates a starter band and enables adding/removing its tracks inside this app. */
    private fun createBandTemplate() {
        currentDocumentName = "Plantilla de banda"
        isNewScoreMode = false
        isManagedBandMode = true
        authoredNotes.clear()
        managedTracks.clear()
        managedTracks.addAll(defaultBandTracks())
        refreshManagedTrackPicker(0)
        lastImportedNoteEdit = null
        visibleTrackIndex = -1
        renderManagedBand()
        status.text = "PLANTILLA MULTIPISTA"
        help.text = "5 pistas de ejemplo. Puedes añadir o quitar pistas con los controles de instrumentos."
        findViewById<Button>(R.id.trackButton).text = "VER PISTAS"
    }

    private fun defaultBandTracks(): List<ManagedTrack> = listOf(
        ManagedTrack("Guitarra rítmica", "Gtr. Rit.", "30", "E4 B3 G3 D3 A2 E2", ":4 (0.6 0.5 0.4) (0.6 0.5 0.4) (0.6 0.5 0.4) (0.6 0.5 0.4)"),
        ManagedTrack("Guitarra solista", "Gtr. Sol.", "29", "E4 B3 G3 D3 A2 E2", ":4 12.1 14.1 15.1 14.1"),
        ManagedTrack("Bajo", "Bajo", "34", "G2 D2 A1 E1", ":4 0.4 0.4 3.4 5.4"),
        ManagedTrack("Batería", "Batería", "percussion", null, ":4 KickHit SnareHit KickHit SnareHit"),
        ManagedTrack("Teclados", "Keys", "0", null, ":4 (E4 G4 B4) (D4 F#4 A4) (C4 E4 G4) (B3 D4 F#4)")
    )

    private fun addManagedTrack() {
        if (!isManagedBandMode) {
            help.text = "Primero crea BANDA 5 PISTAS. La gestión de pistas importadas aún no está habilitada."
            return
        }
        if (managedTracks.size >= 16) {
            Toast.makeText(this, "Máximo 16 pistas en esta herramienta", Toast.LENGTH_LONG).show()
            return
        }
        val name = findViewById<EditText>(R.id.newTrackNameInput).text.toString().trim()
        if (name.isBlank()) {
            Toast.makeText(this, "Escribe el nombre de la nueva pista", Toast.LENGTH_LONG).show()
            return
        }
        val kind = findViewById<Spinner>(R.id.newTrackTypeSpinner).selectedItemPosition
        val track = when (kind) {
            0 -> ManagedTrack(name, "Gtr.", "30", "E4 B3 G3 D3 A2 E2", ":4 (0.6 0.5 0.4) (0.6 0.5 0.4) (0.6 0.5 0.4) (0.6 0.5 0.4)")
            1 -> ManagedTrack(name, "Gtr. Sol.", "29", "E4 B3 G3 D3 A2 E2", ":4 12.1 14.1 15.1 14.1")
            2 -> ManagedTrack(name, "Bajo", "34", "G2 D2 A1 E1", ":4 0.4 0.4 3.4 5.4")
            3 -> ManagedTrack(name, "Batería", "percussion", null, ":4 KickHit SnareHit KickHit SnareHit")
            4 -> ManagedTrack(name, "Keys", "0", null, ":4 (E4 G4 B4) (D4 F#4 A4) (C4 E4 G4) (B3 D4 F#4)")
            else -> ManagedTrack(name, "Cuerdas", "48", null, ":4 E4 G4 B4 A4")
        }
        managedTracks.add(track)
        refreshManagedTrackPicker(managedTracks.lastIndex)
        renderManagedBand()
        status.text = "PISTA AÑADIDA"
        help.text = "${track.name} añadida. Total: ${managedTracks.size} pistas. Selecciona la pista y modifica su patrón en el editor de patrones."
    }

    private fun removeManagedTrack() {
        if (!isManagedBandMode) {
            help.text = "La eliminación de pistas está disponible en las bandas creadas dentro de la aplicación."
            return
        }
        if (managedTracks.isEmpty()) {
            help.text = "No hay pistas que eliminar."
            return
        }
        val removed = managedTracks.removeAt(managedTracks.lastIndex)
        if (managedTracks.isEmpty()) {
            Toast.makeText(this, "No puede quedar una partitura sin pistas; se conservará una guitarra", Toast.LENGTH_LONG).show()
            managedTracks.add(defaultBandTracks().first())
        }
        refreshManagedTrackPicker((managedTracks.lastIndex).coerceAtLeast(0))
        renderManagedBand()
        status.text = "PISTA ELIMINADA"
        help.text = "Se ha eliminado ${removed.name}. Quedan ${managedTracks.size} pistas."
    }

    /** Refreshes the selector without losing the pattern belonging to each track. */
    private fun refreshManagedTrackPicker(selectedIndex: Int) {
        val spinner = findViewById<Spinner>(R.id.managedTrackSpinner)
        refreshingManagedTrackPicker = true
        spinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, managedTracks.mapIndexed { index, track -> "${index + 1}. ${track.name}" }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        if (managedTracks.isNotEmpty()) spinner.setSelection(selectedIndex.coerceIn(0, managedTracks.lastIndex))
        refreshingManagedTrackPicker = false
        if (managedTracks.isNotEmpty()) {
            val track = managedTracks[selectedIndex.coerceIn(0, managedTracks.lastIndex)]
            findViewById<EditText>(R.id.managedPatternInput).setText(track.pattern)
            help.text = patternHelp(track)
        }
    }

    private fun patternHelp(track: ManagedTrack): String = when (track.instrument) {
        "percussion" -> "${track.name}: AlphaTex, por ejemplo :4 KickHit SnareHit KickHit SnareHit."
        "0", "48" -> "${track.name}: AlphaTex, por ejemplo :4 E4 G4 B4 A4 o acordes (E4 G4 B4)."
        else -> "${track.name}: AlphaTex, por ejemplo :4 0.6 3.5 5.4 3.5; acordes (0.6 2.5) y silencios r.4."
    }

    /** Applies AlphaTex note content to the selected track only; other track patterns remain intact. */
    private fun applyManagedTrackPattern() {
        if (!isManagedBandMode || managedTracks.isEmpty()) {
            help.text = "Crea primero una BANDA 5 PISTAS para editar patrones por instrumento."
            return
        }
        val index = findViewById<Spinner>(R.id.managedTrackSpinner).selectedItemPosition
        if (index !in managedTracks.indices) return
        val input = findViewById<EditText>(R.id.managedPatternInput).text.toString().trim()
        if (input.isBlank() || input.length > 2000 || input.contains('\\') || input.contains('{') || input.contains('}') || input.contains('\n')) {
            Toast.makeText(this, "Introduce un patrón AlphaTex de una sola línea (máximo 2000 caracteres), sin directivas ni llaves.", Toast.LENGTH_LONG).show()
            return
        }
        // Keep the user's edit in the model before rebuilding the full multi-track score.
        val previous = managedTracks[index].pattern
        managedTracks[index].pattern = input
        try {
            renderManagedBand()
            status.text = "PATRÓN ACTUALIZADO"
            help.text = "${managedTracks[index].name}: patrón actualizado. Las demás pistas conservan su contenido."
        } catch (error: Exception) {
            managedTracks[index].pattern = previous
            help.text = error.localizedMessage ?: "No se pudo aplicar el patrón. Se ha conservado el anterior."
        }
    }

    private fun renderManagedBand() {
        val title = findViewById<EditText>(R.id.scoreTitleInput).text.toString().trim()
            .ifBlank { "Nueva composición" }.replace("\\", "").replace("\"", "'")
        val tempo = findViewById<EditText>(R.id.tempoInput).text.toString().toIntOrNull()
            ?.takeIf { it in 30..300 } ?: 120
        val tex = buildString {
            append("\\title \"$title\"\n\\tempo $tempo\n")
            managedTracks.forEach { track ->
                append("\\track \"${track.name.replace("\\", "").replace("\"", "'")}\" \"${track.shortName}\" { instrument ${track.instrument} }\n")
                track.tuning?.let { append("\\tuning ($it)\n") }
                append(track.pattern).append("\n")
            }
        }
        scoreView.api.tex(tex)
        visibleTrackIndex = -1
    }

    private fun createNewScore() {
        currentDocumentName = null
        isManagedBandMode = false
        managedTracks.clear()
        isNewScoreMode = true
        authoredNotes.clear()
        status.text = "PARTITURA NUEVA"
        help.text = "Introduce traste, cuerda y figura; después pulsa AÑADIR."
        renderAuthoredScore()
    }

    /** Note-entry workflow for scores created inside this app. Imported GP files remain untouched. */
    private fun addAuthoredNote() {
        if (!isNewScoreMode) {
            Toast.makeText(this, "La entrada directa está disponible en partituras nuevas; no modificamos archivos importados a ciegas.", Toast.LENGTH_LONG).show()
            return
        }
        val fret = findViewById<EditText>(R.id.fretInput).text.toString().toIntOrNull()
        val string = findViewById<EditText>(R.id.stringInput).text.toString().toIntOrNull()
        val duration = findViewById<EditText>(R.id.durationInput).text.toString().toIntOrNull()
        if (fret == null || fret !in 0..24 || string == null || string !in 1..6 || duration !in listOf(1, 2, 4, 8, 16, 32)) {
            Toast.makeText(this, "Traste 0–24, cuerda 1–6 y figura 1, 2, 4, 8, 16 o 32", Toast.LENGTH_LONG).show()
            return
        }
        authoredNotes.add("$fret.$string.$duration")
        renderAuthoredScore()
        status.text = "${authoredNotes.size} NOTAS INTRODUCIDAS"
        help.text = "Nota añadida · $fret.$string · figura $duration. Exporta con GUARDAR GP."
    }

    /** Adds several fretted notes at the same rhythmic position (alphaTex chord syntax). */
    private fun addAuthoredChord() {
        if (!isNewScoreMode) {
            Toast.makeText(this, "Los acordes se añaden por ahora en partituras nuevas.", Toast.LENGTH_LONG).show()
            return
        }
        val raw = findViewById<EditText>(R.id.chordInput).text.toString().trim()
        val duration = findViewById<EditText>(R.id.durationInput).text.toString().toIntOrNull()
        if (duration !in listOf(1, 2, 4, 8, 16, 32, 64, 128, 256)) {
            Toast.makeText(this, "Figura no válida: usa 1, 2, 4, 8, 16, 32, 64, 128 o 256", Toast.LENGTH_LONG).show()
            return
        }
        val pairs = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (pairs.size !in 2..12) {
            Toast.makeText(this, "Escribe de 2 a 12 notas como traste.cuerda; ejemplo: 3.6 2.5 0.4", Toast.LENGTH_LONG).show()
            return
        }
        val parsed = mutableListOf<Pair<Int, Int>>()
        for (pair in pairs) {
            val parts = pair.split('.')
            val fret = parts.getOrNull(0)?.toIntOrNull()
            val string = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size != 2 || fret == null || string == null || fret !in 0..36 || string !in 1..12) {
                Toast.makeText(this, "Cada nota debe ser traste.cuerda; traste 0–36 y cuerda 1–12.", Toast.LENGTH_LONG).show()
                return
            }
            if (parsed.any { it.second == string }) {
                Toast.makeText(this, "Un acorde no puede repetir la misma cuerda.", Toast.LENGTH_LONG).show()
                return
            }
            parsed.add(fret to string)
        }
        val chord = parsed.joinToString(" ") { "${it.first}.${it.second}" }
        authoredNotes.add("($chord).$duration")
        renderAuthoredScore()
        status.text = "ACORDE AÑADIDO"
        help.text = "Acorde de ${parsed.size} notas · figura $duration. Puedes deshacerlo."
    }

    /** Adds a silent beat to a newly authored score. */
    private fun addAuthoredRest() {
        if (!isNewScoreMode) {
            Toast.makeText(this, "Los silencios se añaden por ahora en partituras nuevas.", Toast.LENGTH_LONG).show()
            return
        }
        val duration = findViewById<EditText>(R.id.durationInput).text.toString().toIntOrNull()
        if (duration !in listOf(1, 2, 4, 8, 16, 32, 64, 128, 256)) {
            Toast.makeText(this, "Figura no válida: usa 1, 2, 4, 8, 16, 32, 64, 128 o 256", Toast.LENGTH_LONG).show()
            return
        }
        authoredNotes.add("r.$duration")
        renderAuthoredScore()
        status.text = "SILENCIO AÑADIDO"
        help.text = "Silencio añadido · figura $duration. Puedes deshacerlo."
    }

    private fun undoAuthoredNote() {
        if (!isNewScoreMode) {
            undoImportedNoteEdit()
            return
        }
        if (authoredNotes.isEmpty()) {
            help.text = "No hay notas que deshacer."
            return
        }
        authoredNotes.removeAt(authoredNotes.lastIndex)
        renderAuthoredScore()
        status.text = "${authoredNotes.size} NOTAS"
        help.text = "Última nota eliminada."
    }


    /** Edits one existing fretted note by its zero-based position in the score model. */
    private fun editImportedNote() {
        if (isNewScoreMode) {
            help.text = "Para partituras nuevas utiliza AÑADIR; este panel edita archivos importados."
            return
        }
        val score = scoreView.api.score
        if (score == null) {
            help.text = "Primero abre una partitura Guitar Pro."
            return
        }
        fun number(id: Int): Int? = findViewById<EditText>(id).text.toString().toIntOrNull()
        val trackIndex = number(R.id.editTrackInput)
        val staffIndex = number(R.id.editStaffInput)
        val barIndex = number(R.id.editBarInput)
        val voiceIndex = number(R.id.editVoiceInput)
        val beatIndex = number(R.id.editBeatInput)
        val noteIndex = number(R.id.editNoteInput)
        val newFret = findViewById<EditText>(R.id.fretInput).text.toString().toIntOrNull()
        val newString = findViewById<EditText>(R.id.stringInput).text.toString().toIntOrNull()
        val durationValue = findViewById<EditText>(R.id.durationInput).text.toString().toIntOrNull()
        val dotsValue = findViewById<EditText>(R.id.editDotsInput).text.toString().toIntOrNull()
        val newDuration = when (durationValue) {
            1 -> Duration.Whole
            2 -> Duration.Half
            4 -> Duration.Quarter
            8 -> Duration.Eighth
            16 -> Duration.Sixteenth
            32 -> Duration.ThirtySecond
            64 -> Duration.SixtyFourth
            128 -> Duration.OneHundredTwentyEighth
            256 -> Duration.TwoHundredFiftySixth
            else -> null
        }
        if (trackIndex == null || staffIndex == null || barIndex == null || voiceIndex == null ||
            beatIndex == null || noteIndex == null || newFret == null || newString == null ||
            dotsValue == null || newDuration == null || dotsValue !in 0..2 ||
            trackIndex < 0 || staffIndex < 0 || barIndex < 0 || voiceIndex < 0 || beatIndex < 0 || noteIndex < 0 ||
            newFret !in 0..36 || newString !in 1..12) {
            Toast.makeText(this, "Índices desde 0; traste 0–36, cuerda 1–12, figura 1–256 y puntillos 0–2", Toast.LENGTH_LONG).show()
            return
        }
        try {
            if (trackIndex !in 0 until score.tracks.length.toInt()) error("No existe esa pista")
            val track = score.tracks[trackIndex]
            if (staffIndex !in 0 until track.staves.length.toInt()) error("No existe ese pentagrama")
            val staff = track.staves[staffIndex]
            if (!staff.isStringed || staff.isPercussion) error("Esta herramienta edita notas de instrumentos con cuerdas")
            if (barIndex !in 0 until staff.bars.length.toInt()) error("No existe ese compás")
            val bar = staff.bars[barIndex]
            if (voiceIndex !in 0 until bar.voices.length.toInt()) error("No existe esa voz")
            val voice = bar.voices[voiceIndex]
            if (beatIndex !in 0 until voice.beats.length.toInt()) error("No existe ese pulso")
            val beat = voice.beats[beatIndex]
            if (noteIndex !in 0 until beat.notes.length.toInt()) error("No existe esa nota")
            val note = beat.notes[noteIndex]
            if (!note.isStringed || note.isPercussion) error("La nota seleccionada no es una nota de cuerda")
            val old = NoteEditSnapshot(trackIndex, staffIndex, barIndex, voiceIndex, beatIndex,
                noteIndex, note.fret, note.string, beat.duration, beat.dots)
            note.fret = newFret.toDouble()
            note.string = newString.toDouble()
            beat.duration = newDuration
            beat.dots = dotsValue.toDouble()
            beat.updateDurations()
            lastImportedNoteEdit = old
            scoreView.api.render()
            scoreView.api.loadMidiForScore()
            status.text = "NOTA MODIFICADA"
            help.text = "${track.name} · compás ${barIndex + 1}, pulso ${beatIndex + 1}: traste $newFret, cuerda $newString · figura $durationValue · puntillos $dotsValue. Puedes deshacer la última edición."
        } catch (error: Exception) {
            status.text = "NO SE PUDO EDITAR"
            help.text = error.localizedMessage ?: "Comprueba los índices de pista, pentagrama, compás, voz, pulso y nota."
        }
    }

    private fun undoImportedNoteEdit() {
        val score = scoreView.api.score
        val snapshot = lastImportedNoteEdit
        if (score == null || snapshot == null) {
            help.text = "No hay ninguna edición de nota importada que deshacer."
            return
        }
        try {
            val note = score.tracks[snapshot.track].staves[snapshot.staff].bars[snapshot.bar]
                .voices[snapshot.voice].beats[snapshot.beat].notes[snapshot.note]
            note.fret = snapshot.fret
            note.string = snapshot.string
            val beat = score.tracks[snapshot.track].staves[snapshot.staff].bars[snapshot.bar]
                .voices[snapshot.voice].beats[snapshot.beat]
            beat.duration = snapshot.duration
            beat.dots = snapshot.dots
            beat.updateDurations()
            lastImportedNoteEdit = null
            scoreView.api.render()
            scoreView.api.loadMidiForScore()
            status.text = "EDICIÓN DESHECHA"
            help.text = "La nota ha recuperado traste, cuerda, figura y puntillos originales."
        } catch (error: Exception) {
            help.text = error.localizedMessage ?: "No se pudo restaurar la nota."
        }
    }

    private fun clearAuthoredNotes() {
        if (!isNewScoreMode) {
            help.text = "La edición destructiva de archivos importados aún no está habilitada."
            return
        }
        authoredNotes.clear()
        renderAuthoredScore()
        status.text = "PARTITURA VACÍA"
        help.text = "Se han eliminado las notas de la partitura nueva."
    }

    private fun applyScoreSettings() {
        if (isManagedBandMode) {
            val tempo = findViewById<EditText>(R.id.tempoInput).text.toString().toIntOrNull()
            if (tempo == null || tempo !in 30..300) {
                Toast.makeText(this, "El tempo debe estar entre 30 y 300 BPM", Toast.LENGTH_LONG).show()
                return
            }
            renderManagedBand()
            status.text = "AJUSTES DE BANDA APLICADOS"
            help.text = "${managedTracks.size} pistas · $tempo BPM"
            return
        }
        if (!isNewScoreMode) {
            help.text = "El cambio de título y tempo para partituras importadas requiere edición directa del modelo; aún no se aplica para evitar alterar archivos originales."
            return
        }
        val titleField = findViewById<EditText>(R.id.scoreTitleInput)
        val tempoField = findViewById<EditText>(R.id.tempoInput)
        val title = titleField.text.toString().trim().ifBlank { "Nueva partitura" }
        val tempo = tempoField.text.toString().toIntOrNull()
        if (tempo == null || tempo !in 30..300) {
            Toast.makeText(this, "El tempo debe estar entre 30 y 300 BPM", Toast.LENGTH_LONG).show()
            return
        }
        renderAuthoredScore()
        status.text = "AJUSTES APLICADOS"
        help.text = "$title · $tempo BPM"
    }

    private fun renderAuthoredScore() {
        val bars = mutableListOf<MutableList<String>>()
        var currentBar = mutableListOf<String>()
        var usedQuarterBeats = 0.0
        for (token in authoredNotes) {
            val duration = token.substringAfterLast('.').toInt()
            val noteQuarterBeats = 4.0 / duration
            if (currentBar.isNotEmpty() && usedQuarterBeats + noteQuarterBeats > 4.0001) {
                bars.add(currentBar)
                currentBar = mutableListOf()
                usedQuarterBeats = 0.0
            }
            currentBar.add(token)
            usedQuarterBeats += noteQuarterBeats
            if (usedQuarterBeats >= 3.9999) {
                bars.add(currentBar)
                currentBar = mutableListOf()
                usedQuarterBeats = 0.0
            }
        }
        if (currentBar.isNotEmpty()) bars.add(currentBar)
        val body = if (bars.isEmpty()) "0.1.4" else bars.joinToString(" | ") { it.joinToString(" ") }
        val title = findViewById<EditText>(R.id.scoreTitleInput).text.toString().trim()
            .ifBlank { "Nueva partitura" }.replace("\\", "").replace("\"", "'")
        val tempo = findViewById<EditText>(R.id.tempoInput).text.toString().toIntOrNull()
            ?.coerceIn(30, 300) ?: 120
        val tex = "\\title \"$title\" \\tempo $tempo \\track (\"Guitarra\" \"Gtr.\") { instrument distortionguitar } \\tuning (E4 B3 G3 D3 A2 E2) $body"
        scoreView.api.tex(tex)
    }

    private fun importAndLoad(uri: Uri) {
        isNewScoreMode = false
        isManagedBandMode = false
        managedTracks.clear()
        authoredNotes.clear()
        status.text = "ABRIENDO…"
        try {
            val fileName = queryDisplayName(uri) ?: "partitura_importada"
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "No se pudo leer el archivo seleccionado" }
                val accepted = scoreView.api.load(input)
                check(accepted) { "El motor no reconoce el contenido de este archivo" }
            }
            currentDocumentName = fileName
            preferences.edit().putString("last_uri", uri.toString()).apply()
            findViewById<Button>(R.id.reopenButton).isEnabled = true
            findViewById<Button>(R.id.reopenButton).setOnClickListener { importAndLoad(uri) }
            status.text = "CARGANDO…"
            help.text = fileName
        } catch (error: Exception) {
            status.text = "NO SE PUDO ABRIR"
            help.text = error.localizedMessage ?: "Comprueba que el archivo sea compatible."
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return null
    }
}
