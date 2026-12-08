package io.github.dangtruong96.renewalradar

import io.github.dangtruong96.renewalradar.data.Subscription
import io.github.dangtruong96.renewalradar.domain.Money
import io.github.dangtruong96.renewalradar.domain.SubscriptionImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 6 (QA loop, 2026-12-08): realistic user flow — switching
 * currency mid-edit in the edit form — plus import validation for the
 * ISO 4217 "no currency" code.
 *
 * Two defects fixed here:
 * (1) Switching currency in the edit form silently rewrote the stored
 *     amount by ~100x: the price text was left as-is and re-parsed
 *     under the new currency on save, so USD 12.99 (1299 minor) became
 *     JPY 13 and JPY 1500 became USD 1,500.00 (150000 minor). The
 *     same silent-corruption class as the decimal-comma bugs, reached
 *     through the picker instead of the keyboard. The fix re-derives
 *     the text under the new currency
 *     (`Money.rebaseAmountText`), preserving the stored minor value.
 * (2) An imported backup with currency "XXX" (ISO 4217 "no currency")
 *     passed validation, although the app cannot render it honestly
 *     (`Money.format` produces "?12.99"). Import now rejects XXX.
 */
class Round6CurrencySwitchTest {

    // -- Defect 1: currency switch must preserve the stored amount -----

    @Test
    fun rebase_usdToJpyKeepsMinorValue() {
        // The headline repro: USD 12.99 stored as 1299 minor must still
        // be 1299 minor after switching the form to JPY — before the
        // fix the same text parsed as JPY 13.
        assertEquals("1299", Money.rebaseAmountText("12.99", "USD", "JPY"))
        assertEquals(1299L, Money.parseToMinor(
            Money.rebaseAmountText("12.99", "USD", "JPY"), "JPY"))
    }

    @Test
    fun rebase_jpyToUsdKeepsMinorValue() {
        // JPY 1500 stored as 1500 minor must still be 1500 minor after
        // switching to USD — before the fix it became USD 1,500.00.
        assertEquals("15", Money.rebaseAmountText("1500", "JPY", "USD"))
        assertEquals(1500L, Money.parseToMinor(
            Money.rebaseAmountText("1500", "JPY", "USD"), "USD"))
    }

    @Test
    fun rebase_eurDecimalCommaToJpy() {
        assertEquals("1299", Money.rebaseAmountText("12,99", "EUR", "JPY"))
        assertEquals("12.99", Money.rebaseAmountText("12,99", "EUR", "USD"))
    }

    @Test
    fun rebase_groupedAndThreeDigitCurrencies() {
        assertEquals("15", Money.rebaseAmountText("1,500", "JPY", "USD"))
        assertEquals("123.45", Money.rebaseAmountText("12.345", "BHD", "USD"))
        assertEquals("12.345", Money.rebaseAmountText("123.45", "USD", "BHD"))
        assertEquals("1500", Money.rebaseAmountText("15", "USD", "JPY"))
    }

    @Test
    fun rebase_sameCurrencyLeavesTextAlone() {
        assertEquals("12.99", Money.rebaseAmountText("12.99", "USD", "USD"))
        assertEquals("abc", Money.rebaseAmountText("abc", "USD", "USD"))
    }

    @Test
    fun rebase_unparseableTextLeftUntouched() {
        // Empty / invalid text cannot be re-derived; leave it so the
        // save-time error still reports it instead of inventing a value.
        assertEquals("", Money.rebaseAmountText("", "USD", "JPY"))
        assertEquals("abc", Money.rebaseAmountText("abc", "USD", "JPY"))
        assertEquals("-5", Money.rebaseAmountText("-5", "USD", "JPY"))
    }

    @Test
    fun rebase_preservesMinorAcrossAllSupportedPairs() {
        val amounts = listOf(0L, 1L, 99L, 1299L, 123456L, 1000000L)
        for (from in Money.SUPPORTED_CURRENCIES) {
            for (to in Money.SUPPORTED_CURRENCIES) {
                for (amount in amounts) {
                    val text = Money.minorToPlainString(amount, from)
                    val rebased = Money.rebaseAmountText(text, from, to)
                    assertEquals(
                        "rebase $text $from->$to changed the amount",
                        amount, Money.parseToMinor(rebased, to)
                    )
                }
            }
        }
    }

    // -- Defect 2: ISO 4217 "XXX" (no currency) is not importable ------

    @Test
    fun import_rejectsNoCurrencyCode() {
        val sub = Subscription(
            name = "X", amountMinor = 1299, currency = "XXX",
            cycle = "MONTHLY", anchorDate = "2026-01-15"
        )
        assertFalse(SubscriptionImport.isValid(sub))
    }

    @Test
    fun import_stillAcceptsRealCodesOutsideTheEditorList() {
        // Guards: a hand-edited backup may use a real code the editor
        // does not offer — those must keep passing.
        for (code in listOf("CHF", "SGD", "AUD", "KRW", "XAU")) {
            val sub = Subscription(
                name = "X", amountMinor = 1299, currency = code,
                cycle = "MONTHLY", anchorDate = "2026-01-15"
            )
            assertTrue("expected $code to stay importable", SubscriptionImport.isValid(sub))
        }
    }
}
