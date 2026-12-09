package dev.az100eq

import dev.az100eq.core.Genre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreItemTest {
    private fun icon(name: String) = GenreLook.suggest(name).icon
    private fun word(name: String) = GenreLook.suggest(name).word

    @Test fun namesSuggestPictograms() {
        assertEquals(SoundIcon.BLAST, icon("Action movies"))
        assertEquals(SoundIcon.MASK, icon("Drama"))
        assertEquals(SoundIcon.GHOST, icon("Horror films"))
        assertEquals(SoundIcon.ROCKET, icon("Sci-fi"))
        assertEquals(SoundIcon.TV, icon("TV shows"))
        assertEquals(SoundIcon.FILM, icon("Movie"))
        assertEquals(SoundIcon.BOOK, icon("audio_books"))
        assertEquals(SoundIcon.BOOK, icon("Audiobooks"))
        // the genre word wins over the voice word
        assertEquals(SoundIcon.LEAF, icon("Female acoustic"))
        assertEquals(SoundIcon.LEAF, icon("Male Acoustic"))
        assertEquals(SoundIcon.MIC, icon("Female vocals"))
        // "warm" isn't "war", "subtle" isn't "sub"
        assertEquals(null, icon("Warm subtle"))
    }

    @Test fun otherwiseTheFirstWordIsTheIcon() {
        assertEquals("Warm", word("Warm subtle"))
        assertEquals("Zen", word("Zen garden"))
        // too long for a tile: a note instead
        assertEquals(SoundIcon.NOTE, icon("Documentary"))
        assertNull(word("Documentary"))
    }

    @Test fun wordsAreTrimmedToSevenLetters() {
        assertEquals("Docume", GenreLook.cleanWord(" Docume "))
        assertEquals("Documen", GenreLook.cleanWord("Documentary"))
        assertEquals("Sci fi", GenreLook.cleanWord("Sci   fi"))
        assertNull(GenreLook.cleanWord("   "))
    }

    @Test fun keysAndPresetNames() {
        assertEquals("my_1", GenreItem.nextKey(GenreItem.BUILT_IN.map { it.key }))
        assertEquals("my_4", GenreItem.nextKey(listOf("ROCK", "my_1", "my_3")))
        val rock = GenreItem.of(Genre.ROCK)
        assertEquals("genre_rock", rock.presetName)
        assertEquals(GenreGroup.MUSIC, rock.group)
        assertEquals(GenreGroup.MUSIC, GenreItem.of(Genre.PODCAST).group)
        val mine = GenreItem("my_2", "Action", "", GenreGroup.SCREEN, GenreLook.of(SoundIcon.BLAST), null)
        assertEquals("genre_my_2", mine.presetName)
        assertTrue(mine.mine)
    }

    @Test fun namesSuggestHeadings() {
        assertEquals(GenreGroup.SCREEN, GenreGroup.suggest("Action movies"))
        assertEquals(GenreGroup.SCREEN, GenreGroup.suggest("Documentary"))
        assertEquals(GenreGroup.SCREEN, GenreGroup.suggest("TV shows"))
        assertEquals(GenreGroup.SPOKEN, GenreGroup.suggest("Audiobooks"))
        assertEquals(GenreGroup.SPOKEN, GenreGroup.suggest("Talk radio"))
        assertEquals(GenreGroup.MUSIC, GenreGroup.suggest("Female acoustic"))
    }

    @Test fun pictureChoicesLeaveOutNonGenreIcons() {
        assertTrue(SoundIcon.INFO !in GenreLook.PICTURES)
        assertTrue(SoundIcon.TUNE !in GenreLook.PICTURES)
        assertTrue(GenreItem.BUILT_IN.all { it.look.icon in GenreLook.PICTURES })
    }
}
