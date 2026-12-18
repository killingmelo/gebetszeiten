package de.gebetszeiten.prayer

import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfficialAlternativeTest {

    private val porvoo = DiyanetPlace(12939, "PORVOO", "PORVOO", "FI", 60.39233, 25.66507)

    @Test fun `Ort ohne Zeiten bekommt den naechsten Diyanet-Ort angeboten`() {
        // Loviisa: Porvoo liegt 31 km entfernt, jenseits der 25 km fuer die
        // stille Uebernahme, aber innerhalb des Angebotsradius.
        assertEquals(
            OfficialAlternative(porvoo, 31),
            officialAlternative(TimesSourceBadge.None, porvoo, 31.2),
        )
    }

    @Test fun `auch bei eingeschaltetem Notausgang wird die amtliche Alternative angeboten`() {
        assertEquals(
            OfficialAlternative(porvoo, 31),
            officialAlternative(TimesSourceBadge.Calculated, porvoo, 31.2),
        )
    }

    @Test fun `Treffer mit amtlichen Zeiten bekommt kein Angebot`() {
        assertNull(officialAlternative(TimesSourceBadge.Official("Porvoo", 3), porvoo, 3.0))
        assertNull(officialAlternative(TimesSourceBadge.Bundled("Nürnberg"), porvoo, 3.0))
    }

    @Test fun `zu weit entfernter Ort wird nicht angeboten`() {
        assertNull(officialAlternative(TimesSourceBadge.None, porvoo, 60.5))
        assertEquals(
            OfficialAlternative(porvoo, 60),
            officialAlternative(TimesSourceBadge.None, porvoo, 60.0),
        )
    }

    @Test fun `ohne Kandidat kein Angebot`() {
        assertNull(officialAlternative(TimesSourceBadge.None, null, null))
    }
}
