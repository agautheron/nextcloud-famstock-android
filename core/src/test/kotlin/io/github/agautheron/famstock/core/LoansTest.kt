package io.github.agautheron.famstock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoansTest {
    private fun item(vararg loans: Loan) = Item(id = 1, category = "bike", name = "VTT", loans = loans.toList())
    private fun loan(id: String, direction: String = Loan.LENT, due: String? = null, returned: String? = null) =
        Loan(id, direction, "Paul", start = "2026-11-01", due = due, returned = returned)

    @Test fun startAndEndALoan() {
        val started = emptyList<Loan>().startLoan(Loan.LENT, " Paul ", "2026-11-01", due = "2026-11-15", id = "a")!!
        assertEquals("Paul", started.single().person)
        assertNull("only one loan at a time", started.startLoan(Loan.BORROWED, "Léa", "2026-11-02"))
        assertNull("a name is needed", emptyList<Loan>().startLoan(Loan.LENT, " ", "2026-11-02"))
        assertNull("due after start", emptyList<Loan>().startLoan(Loan.LENT, "Léa", "2026-11-02", due = "2026-11-01"))

        val extended = started.changeDue("2026-11-30")
        assertEquals("2026-11-30", extended.single().due)
        assertEquals("due before start ignored", "2026-11-30", extended.changeDue("2026-10-01").single().due)

        val ended = extended.endLoan("2026-12-01")
        assertEquals("2026-12-01", ended.single().returned)
        assertEquals(2, ended.startLoan(Loan.LENT, "Léa", "2026-12-02")!!.size)
        assertEquals("returned never before start", "2026-11-01", started.endLoan("2026-10-01").single().returned)
    }

    @Test fun filters() {
        val today = "2026-12-05"
        val lent = item(loan("a", due = "2026-12-10"))
        val overdue = item(loan("b", due = "2026-12-01"))
        val borrowed = item(loan("c", Loan.BORROWED))
        val givenBack = item(loan("d", Loan.BORROWED, returned = "2026-11-20"))
        val cameBack = item(loan("e", returned = "2026-11-20"))
        val plain = item()
        val all = listOf(lent, overdue, borrowed, givenBack, cameBack, plain)
        fun shown(f: LoanFilter) = all.filter { f.matches(it, today) }

        assertEquals(listOf(lent, overdue, borrowed, cameBack, plain), shown(LoanFilter.ALL))
        assertEquals(listOf(lent, overdue), shown(LoanFilter.LENT))
        assertEquals(listOf(borrowed), shown(LoanFilter.BORROWED))
        assertEquals(listOf(overdue), shown(LoanFilter.OVERDUE))
        assertEquals(listOf(givenBack), shown(LoanFilter.GIVEN_BACK))
        assertTrue(givenBack.isGivenBack)
        assertFalse(cameBack.isGivenBack)
        assertFalse("due today is not overdue", item(loan("f", due = today)).activeLoan!!.isOverdue(today))
    }

    @Test fun peopleSuggestions() {
        val items = listOf(
            item(Loan("a", person = "Paul", contact = "06 01", start = "2026-01-01", returned = "2026-01-02")),
            item(Loan("b", person = "paul", contact = "06 02", start = "2026-05-01"), Loan("c", person = "Léa", start = "2026-03-01")),
        )
        assertEquals(listOf("paul" to "06 02", "Léa" to ""), knownPeople(items))
    }

    @Test fun serverJsonWithExtraAndLoans() {
        val item = FamStockJson.decodeFromString(Item.serializer(), """{"id":3,"category":"bike","name":"VTT",
            "extra":{"frame":"WTU1","helmet":"1"},
            "loans":[{"id":"x1","direction":"borrowed","person":"Léa","contact":"","start":"2026-11-01","due":null,"returned":null,"notes":"","by":"admin"}]}""")
        assertEquals("WTU1", item.extra["frame"])
        assertEquals("admin", item.activeLoan!!.by)
        assertFalse(item.activeLoan!!.isLent)
        val old = FamStockJson.decodeFromString(Item.serializer(), """{"id":3,"category":"bike","name":"VTT"}""")
        assertTrue(old.extra.isEmpty() && old.loans.isEmpty())

        val category = FamStockJson.decodeFromString(Category.serializer(), """{"id":1,"key":"bike","name":"Bikes",
            "fields":[{"key":"frame","label":"Frame number","type":"text"}]}""")
        assertEquals("frame", category.fields.single().key)

        val sent = FamStockJson.encodeToString(ItemFields.serializer(), item.fields())
        assertTrue(sent, sent.contains("\"extra\":{\"frame\":\"WTU1\",\"helmet\":\"1\"}"))
        assertTrue(sent, sent.contains("\"person\":\"Léa\""))
        assertFalse("null dates are left out", sent.contains("\"due\":null"))
    }

    @Test fun remindersForTheUserWhoRecordedTheLoan() {
        val state = StoreState(items = listOf(
            Item(1, "bike", "VTT", loans = listOf(Loan("a", person = "Paul", start = "2026-11-01", due = "2026-11-20", by = "lea"))),
            Item(2, "bike", "BMX", loans = listOf(Loan("b", person = "Tom", start = "2026-11-01", due = "2026-11-20", by = "papa"))),
            Item(-1, "bike", "Draisienne", loans = listOf(Loan("c", Loan.BORROWED, "Zoé", start = "2026-11-01", due = "2026-11-02"))),
            Item(3, "bike", "Trott", loans = listOf(Loan("d", person = "Tom", start = "2026-11-01", due = "2026-12-20", by = "lea"))),
        ))
        val reminders = state.overdueReminders("Lea", "2026-12-05")
        assertEquals(listOf(1L, -1L), reminders.map { it.item.id })
        assertEquals("1/a@2026-11-20", reminders.first().key)
    }
}
