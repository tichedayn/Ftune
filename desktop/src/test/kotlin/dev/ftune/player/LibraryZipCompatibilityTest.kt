package dev.ftune.player

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject

class LibraryZipCompatibilityTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun currentZipRoundTripPreservesLanguageAndAudio() {
        val sourceDir = temporaryFolder.newFolder("source")
        val trackFile = File(sourceDir, "song.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val sourceStore = LibraryStore(File(temporaryFolder.root, "source-store.json")).apply {
            language = "ru"
        }
        val archive = ByteArrayOutputStream()

        LibraryExport.write(ExportFormat.ZIP, archive, listOf(Track(trackFile, "song", "Artist", null)), sourceStore)

        val destination = temporaryFolder.newFolder("destination")
        val destinationStore = LibraryStore(File(temporaryFolder.root, "destination-store.json"))
        val result = LibraryImport.importZip(ByteArrayInputStream(archive.toByteArray()), destination, destinationStore)

        assertEquals(1, result.imported)
        assertTrue(File(destination, "song.m4a").exists())
        assertEquals("ru", destinationStore.language)
    }

    @Test
    fun importsLegacyManifestWithWindowsPathSeparators() {
        val manifest = JSONObject()
            .put("tracks", org.json.JSONArray().put(
                JSONObject()
                    .put("title", "legacy")
                    .put("file", "tracks\\legacy.mp3")
                    .put("url", "https://example.com/legacy")
                    .put("groups", org.json.JSONArray().put("Favorites"))
            ))
            .toString()
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("tracks/legacy.mp3"))
            zip.write(byteArrayOf(4, 5, 6))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("LIBRARY.JSON"))
            zip.write(manifest.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val destination = temporaryFolder.newFolder("legacy-destination")
        val store = LibraryStore(File(temporaryFolder.root, "legacy-store.json"))
        val result = LibraryImport.importZip(ByteArrayInputStream(archive.toByteArray()), destination, store)

        assertEquals(1, result.imported)
        assertEquals("https://example.com/legacy", store.sourceUrl("legacy"))
        assertEquals(listOf("legacy"), store.groups()["Favorites"])
    }

    @Test
    fun duplicateAudioInZipReusesExistingTrackAndRemapsMetadata() {
        val destination = temporaryFolder.newFolder("duplicate-destination")
        File(destination, "existing.m4a").writeBytes(byteArrayOf(7, 8, 9))
        val manifest = JSONObject()
            .put("tracks", org.json.JSONArray().put(
                JSONObject()
                    .put("title", "renamed")
                    .put("file", "tracks/renamed.mp3")
                    .put("url", "https://example.com/renamed")
                    .put("playlists", org.json.JSONArray().put("Favorites"))
            ))
            .put("state", JSONObject().put(
                "playlists",
                org.json.JSONArray().put(
                    JSONObject().put("name", "Remembered").put("tracks", org.json.JSONArray().put("renamed"))
                )
            ))
            .toString()
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("tracks/renamed.mp3"))
            zip.write(byteArrayOf(7, 8, 9))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("library.json"))
            zip.write(manifest.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val store = LibraryStore(File(temporaryFolder.root, "duplicate-store.json"))

        val result = LibraryImport.importZip(ByteArrayInputStream(archive.toByteArray()), destination, store)

        assertEquals(0, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(setOf("existing"), result.bases)
        assertEquals("https://example.com/renamed", store.sourceUrl("existing"))
        assertEquals(listOf("existing"), store.groups()["Favorites"])
        assertEquals(listOf("existing"), store.groups()["Remembered"])
        assertEquals(1, destination.listFiles()!!.count { it.extension in AUDIO_EXT })
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>, charset: java.nio.charset.Charset = Charsets.UTF_8): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, charset).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun importBytes(bytes: ByteArray, dir: File, store: LibraryStore) =
        LibraryImport.importZip({ ByteArrayInputStream(bytes) }, dir, store)

    @Test
    fun exportedManifestKeepsFieldsOldVersionsRead() {
        val src = temporaryFolder.newFolder("manifest-src")
        val song = File(src, "song.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        File(src, "song.txt").writeText("Artist")
        val store = LibraryStore(File(temporaryFolder.root, "manifest-store.json"))
        val archive = ByteArrayOutputStream()
        LibraryExport.write(ExportFormat.ZIP, archive, listOf(Track(song, "song", "Artist", null)), store)

        var manifest: JSONObject? = null
        val names = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(archive.toByteArray())).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                names += e.name
                if (e.name == "library.json") manifest = JSONObject(String(zip.readBytes(), Charsets.UTF_8))
            }
        }
        assertEquals("library.json", names.first())
        val m = manifest!!
        assertEquals(1, m.getInt("version"))
        assertEquals(LibraryExport.FORMAT_REVISION, m.getInt("format"))
        assertNotNull(m.optJSONObject("state"))
        val t = m.getJSONArray("tracks").getJSONObject(0)
        assertEquals("tracks/song.m4a", t.getString("file"))
        assertEquals("Artist", t.getString("artist"))
        // автор лежит в library.json, отдельного текстовика больше нет
        assertFalse(names.any { it.endsWith(".txt") })
    }

    @Test
    fun exportSkipsTrackWhoseFileVanished() {
        val src = temporaryFolder.newFolder("vanish-src")
        val kept = File(src, "kept.m4a").apply { writeBytes(byteArrayOf(1)) }
        val gone = File(src, "gone.m4a")
        val store = LibraryStore(File(temporaryFolder.root, "vanish-store.json"))
        val archive = ByteArrayOutputStream()
        LibraryExport.write(
            ExportFormat.ZIP, archive,
            listOf(Track(kept, "kept", "", null), Track(gone, "gone", "", null)), store
        )
        val dst = temporaryFolder.newFolder("vanish-dst")
        val r = importBytes(archive.toByteArray(), dst, LibraryStore(File(temporaryFolder.root, "vanish-dst.json")))
        assertEquals(1, r.imported)
        assertTrue(File(dst, "kept.m4a").exists())
        assertFalse(File(dst, "gone.m4a").exists())
    }

    @Test
    fun archiveWithoutStateAndWithoutManifestStillImportsTracks() {
        val dst = temporaryFolder.newFolder("bare-dst")
        val bytes = zipOf("music/a.mp3" to byteArrayOf(1), "music/a.jpg" to byteArrayOf(9), "music/a.txt" to "Band".toByteArray())
        val r = importBytes(bytes, dst, LibraryStore(File(temporaryFolder.root, "bare-store.json")))
        assertEquals(1, r.imported)
        assertEquals(null, r.state)
        assertTrue(File(dst, "a.jpg").exists())
        assertEquals("Band", File(dst, "a.txt").readText())
    }

    @Test
    fun coverBeforeAudioInArchiveIsStillAttached() {
        val dst = temporaryFolder.newFolder("order-dst")
        val bytes = zipOf("tracks/b.jpg" to byteArrayOf(5), "tracks/b.txt" to "Who".toByteArray(), "tracks/b.mp3" to byteArrayOf(2))
        val r = importBytes(bytes, dst, LibraryStore(File(temporaryFolder.root, "order-store.json")))
        assertEquals(1, r.imported)
        assertTrue(File(dst, "b.jpg").exists())
        assertTrue(File(dst, "b.txt").exists())
    }

    @Test
    fun sameNameDifferentContentIsKeptUnderNewNameWithItsCover() {
        val dst = temporaryFolder.newFolder("clash-dst")
        File(dst, "song.mp3").writeBytes(byteArrayOf(1, 1, 1))
        File(dst, "song.jpg").writeBytes(byteArrayOf(7))
        val manifest = JSONObject()
            .put("tracks", org.json.JSONArray().put(
                JSONObject().put("title", "song").put("file", "tracks/song.mp3").put("playlists", org.json.JSONArray().put("Mix"))
            ))
            .put("state", JSONObject().put("history", org.json.JSONArray().put(JSONObject().put("track", "song").put("at", 1_700_000_000_000L))))
            .toString()
        val bytes = zipOf(
            "library.json" to manifest.toByteArray(),
            "tracks/song.mp3" to byteArrayOf(2, 2, 2),
            "tracks/song.jpg" to byteArrayOf(8)
        )
        val store = LibraryStore(File(temporaryFolder.root, "clash-store.json"))
        val r = importBytes(bytes, dst, store)

        assertEquals(1, r.imported)
        assertEquals(1, r.renamed)
        assertEquals(listOf<Byte>(1, 1, 1), File(dst, "song.mp3").readBytes().toList())
        assertEquals(listOf<Byte>(7), File(dst, "song.jpg").readBytes().toList())
        assertEquals(listOf<Byte>(2, 2, 2), File(dst, "song (2).mp3").readBytes().toList())
        assertEquals(listOf<Byte>(8), File(dst, "song (2).jpg").readBytes().toList())
        assertEquals(listOf("song (2)"), store.groups()["Mix"])
    }

    @Test
    fun namesIllegalOnWindowsAreSanitizedAndPlaylistsFollow() {
        val dst = temporaryFolder.newFolder("illegal-dst")
        val manifest = JSONObject()
            .put("tracks", org.json.JSONArray().put(
                JSONObject().put("title", "AC/DC: Live?").put("file", "tracks/AC_DC: Live?.mp3")
            ))
            .put("state", JSONObject().put("playlists", org.json.JSONArray().put(
                JSONObject().put("name", "Rock").put("tracks", org.json.JSONArray().put("AC_DC: Live?"))
            )))
            .toString()
        val bytes = zipOf("library.json" to manifest.toByteArray(), "tracks/AC_DC: Live?.mp3" to byteArrayOf(4, 4))
        val store = LibraryStore(File(temporaryFolder.root, "illegal-store.json"))
        val r = importBytes(bytes, dst, store)
        assertEquals(1, r.imported)
        assertEquals(1, r.renamed)
        assertTrue(File(dst, "AC_DC_ Live_.mp3").exists())
        assertEquals(listOf("AC_DC_ Live_"), store.groups()["Rock"])
    }

    @Test
    fun nameTakenByFolderIsNeverOverwritten() {
        val dst = temporaryFolder.newFolder("folder-dst")
        File(dst, "blocked.mp3").mkdirs()
        val bytes = zipOf("tracks/blocked.mp3" to byteArrayOf(1), "tracks/fine.mp3" to byteArrayOf(2))
        val r = importBytes(bytes, dst, LibraryStore(File(temporaryFolder.root, "folder-store.json")))
        assertEquals(2, r.imported)
        assertTrue(File(dst, "blocked.mp3").isDirectory)
        assertTrue(File(dst, "blocked (2).mp3").isFile)
        assertTrue(File(dst, "fine.mp3").isFile)
    }

    @Test
    fun legacyStateValuesAreNormalized() {
        val dst = temporaryFolder.newFolder("state-dst")
        val manifest = JSONObject()
            .put("tracks", org.json.JSONArray())
            .put("state", JSONObject()
                .put("settings", JSONObject()
                    .put("repeat", 2)
                    .put("shuffle", "true")
                    .put("language", "EN")
                    .put("crossfade_sec", 99)
                    .put("eq_on", 1))
                .put("history", org.json.JSONArray()
                    .put(JSONObject().put("track", "x").put("at", 1_700_000_000L))))
            .toString()
        val store = LibraryStore(File(temporaryFolder.root, "state-store.json"))
        val r = importBytes(zipOf("library.json" to manifest.toByteArray()), dst, store)
        assertEquals(true, r.state?.settings)
        assertEquals(2, store.repeatMode)
        assertTrue(store.shuffle)
        assertEquals("en", store.language)
        assertEquals(AudioFx.MAX_FADE_SEC, store.crossfadeSec)
        assertTrue(store.eqEnabled)
        assertEquals(1, r.state?.history)
    }

    @Test
    fun namesInOldWindowsCodePageAreReadWithFallback() {
        val dst = temporaryFolder.newFolder("cp866-dst")
        val cp866 = java.nio.charset.Charset.forName("IBM866")
        val bytes = zipOf("музыка/песня.mp3" to byteArrayOf(3, 3), charset = cp866)
        val r = importBytes(bytes, dst, LibraryStore(File(temporaryFolder.root, "cp866-store.json")))
        assertEquals(1, r.imported)
        assertTrue(File(dst, "песня.mp3").exists())
    }
}
