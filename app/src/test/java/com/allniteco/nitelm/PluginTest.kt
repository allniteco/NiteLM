package com.allniteco.nitelm

import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Document
import com.allniteco.nitelm.core.LibraryData
import com.allniteco.nitelm.core.Skill
import com.allniteco.nitelm.core.Tool
import com.allniteco.nitelm.core.builtInSkills
import com.allniteco.nitelm.core.inCircles
import com.allniteco.nitelm.core.phoneAnswer
import com.allniteco.nitelm.core.toolNotes
import com.allniteco.nitelm.core.withRestored
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginTest {
    private val skill = Skill("s1", "Chef", "Answer as a chef.")
    private val file = Document("d1", "Recipes.txt", skill.files, emptySet(), 10)
    private val data = LibraryData(skills = listOf(skill), documents = listOf(file))

    @Test fun aSkillReachesOnlyTheChatsThatUseIt() {
        val chef = Conversation(skill = "s1")
        assertEquals("Answer as a chef.", data.style(chef))
        assertEquals("Speak.\n\nAnswer as a chef.", data.style(chef, "Speak."))
        assertEquals(listOf(file), data.documentsFor(chef))
        assertNull(data.style(Conversation()))
        assertTrue(data.documentsFor(Conversation()).isEmpty())
        assertNull("a deleted skill", LibraryData().style(chef))
        assertEquals(builtInSkills[0].instructions, data.style(Conversation(skill = builtInSkills[0].id)))
    }

    @Test fun deletingEveryChatKeepsASkillsFiles() = assertEquals(listOf(file), data.withoutChats { false }.documents)

    @Test fun aBackupAddsOnlyMissingSkills() {
        val other = Skill("s2", "Coach", "Cheer.")
        assertEquals(listOf(skill, other), data.withRestored(LibraryData(skills = listOf(skill.copy(name = "Old"), other)), emptySet()).skills)
    }

    @Test fun anAnswerThatRepeatsItselfIsNotCarriedOn() {
        val line = "- three to three (corrected spelling)\n- apple to apples (corrected plural)\n"
        assertTrue(inCircles("Changes:\n" + line.repeat(6) + "- three to"))
        assertTrue(!inCircles((1..40).joinToString("\n") { "$it. Step number $it is done before step ${it + 1}, never after it." }))
        assertTrue(!inCircles("Short."))
    }

    @Test fun aToolThatIsOffIsNotUsed() {
        assertTrue(toolNotes("What is 12*12 today?").size == 2)
        assertEquals(listOf("Calculator: 12*12 = 144"), toolNotes("What is 12*12 today?", off = setOf(Tool.Clock)))
        assertTrue(toolNotes("What is 12*12 today?", off = setOf(Tool.Clock, Tool.Calculator)).isEmpty())
        val timer = "Set a timer for 10 minutes"
        assertEquals("Timers and alarms are turned off. You can turn them on in Settings, under Plugins.", phoneAnswer(timer, off = setOf(Tool.Alarms)))
        assertTrue(phoneAnswer(timer, off = setOf(Tool.Calendar))!!.startsWith("Here"))
    }

    private fun converted(ask: String) = toolNotes(ask, off = setOf(Tool.Clock)).firstOrNull()?.removePrefix("Calculator: ")

    @Test fun unitsAreConvertedExactly() = listOf(
        "Convert 10 kg to pounds" to "10 kg = 22.04623 pounds",
        "what is 5 miles in km?" to "5 miles = 8.04672 km",
        "how many feet are in a mile" to "1 miles = 5280 feet",
        "How many seconds in a day?" to "1 days = 86400 seconds",
        "98.6 F to C" to "98.6 °F = 37 °C",
        "what is -40°C in °F" to "-40 °C = -40 °F",
        "25 degrees celsius in fahrenheit" to "25 °C = 77 °F",
        "5'11\" in cm" to "71 inches = 180.34 cm",
        "I am 5 feet 11 inches in meters" to "71 inches = 1.8034 m",
        "100 km/h to mph" to "100 km/h = 62.13712 mph",
        "1,200 sq ft in square meters" to "1200 square feet = 111.4836 square metres",
        "2 cups to ml" to "2 US cups = 473.1765 ml",
        "10 in to cm" to "10 inches = 25.4 cm",
        "3 litres in gallons" to "3 litres = 0.7925162 US gallons",
    ).forEach { (ask, expected) -> assertEquals(ask, expected, converted(ask)) }

    @Test fun whatIsNoConversionIsLeftAlone() = listOf("Run 100 m in 10 s", "What is 5 km + 3 km in miles?", "5 kg in miles", "meet me at 5 in the gym", "I have a cat in a box",
        "a day in the life of a doctor", "Go from 10 C to D", "-5 kg to pounds", "5 km and 3 m in feet", "-500 C to F").forEach { assertNull(it, converted(it)) }
}
