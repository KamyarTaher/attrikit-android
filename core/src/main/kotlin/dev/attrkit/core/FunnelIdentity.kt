package dev.attrkit.core

import java.security.MessageDigest
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

/**
 * Client-side normalized and SHA-256 hashed first-party user identity for ad-network advanced
 * matching. Raw inputs are normalized and hashed on the device by [from]; raw PII is never stored
 * or transmitted.
 */
data class FunnelIdentity(
    val emailHash: String? = null,
    val phoneHash: String? = null,
    val phoneDigitsHash: String? = null,
    val firstNameHash: String? = null,
    val lastNameHash: String? = null,
    val dobHash: String? = null,
    val gender: String? = null,
) {
    val isEmpty: Boolean
        get() = emailHash == null &&
            phoneHash == null &&
            phoneDigitsHash == null &&
            firstNameHash == null &&
            lastNameHash == null &&
            dobHash == null &&
            gender == null

    /** Merges non-null fields from [other] on top of this identity without clearing existing ones. */
    fun merge(other: FunnelIdentity): FunnelIdentity = FunnelIdentity(
        emailHash = other.emailHash ?: emailHash,
        phoneHash = other.phoneHash ?: phoneHash,
        phoneDigitsHash = other.phoneDigitsHash ?: phoneDigitsHash,
        firstNameHash = other.firstNameHash ?: firstNameHash,
        lastNameHash = other.lastNameHash ?: lastNameHash,
        dobHash = other.dobHash ?: dobHash,
        gender = other.gender ?: gender,
    )

    internal fun toJsonValue(): Map<String, Any?> = linkedMapOf<String, Any?>().also { json ->
        emailHash?.let { json["email_hash"] = it }
        phoneHash?.let { json["phone_hash"] = it }
        phoneDigitsHash?.let { json["phone_digits_hash"] = it }
        firstNameHash?.let { json["first_name_hash"] = it }
        lastNameHash?.let { json["last_name_hash"] = it }
        dobHash?.let { json["dob_hash"] = it }
        gender?.let { json["gender"] = it }
    }

    internal fun encode(): String = listOf(
        emailHash.orEmpty(),
        phoneHash.orEmpty(),
        phoneDigitsHash.orEmpty(),
        firstNameHash.orEmpty(),
        lastNameHash.orEmpty(),
        dobHash.orEmpty(),
        gender.orEmpty(),
    ).joinToString("\t")

    companion object {
        private val DOB_DASH = Regex("^([0-9]{4})-([0-9]{2})-([0-9]{2})$")
        private val DOB_SLASH = Regex("^([0-9]{4})/([0-9]{2})/([0-9]{2})$")
        private val DOB_COMPACT = Regex("^([0-9]{4})([0-9]{2})([0-9]{2})$")
        private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

        private val TRUNK_ZERO_PRESERVED_COUNTRIES = setOf("IT", "SM", "VA")
        private val NO_TRUNK_PREFIX_LENGTHS: Map<String, IntRange> = mapOf(
            "IS" to 7..7,
            "NO" to 8..8,
            "DK" to 8..8,
            "SG" to 8..8,
            "HK" to 8..8,
            "MT" to 8..8,
            "CY" to 8..8,
            "EE" to 7..8,
            "ES" to 9..9,
            "PT" to 9..9,
            "CZ" to 9..9,
            "PL" to 9..9,
            "LU" to 8..9,
            "IT" to 9..10,
            "GR" to 10..10,
            "MX" to 10..10,
        )

        /**
         * Comprehensive static ISO 3166-1 alpha-2 to ITU-T E.164 calling code map.
         */
        private val COUNTRY_CALLING_CODES: Map<String, String> = mapOf(
            // NANP (+1)
            "US" to "1", "CA" to "1", "AG" to "1", "AI" to "1", "AS" to "1", "BB" to "1",
            "BM" to "1", "BS" to "1", "DM" to "1", "DO" to "1", "GD" to "1", "GU" to "1",
            "JM" to "1", "KN" to "1", "KY" to "1", "LC" to "1", "MP" to "1", "MS" to "1",
            "PR" to "1", "SX" to "1", "TC" to "1", "TT" to "1", "VC" to "1", "VG" to "1",
            "VI" to "1",
            // Zone 2: Africa & Atlantic islands
            "EG" to "20", "SS" to "211", "MA" to "212", "EH" to "212", "DZ" to "213", "TN" to "216",
            "LY" to "218", "GM" to "220", "SN" to "221", "MR" to "222", "ML" to "223", "GN" to "224",
            "CI" to "225", "BF" to "226", "NE" to "227", "TG" to "228", "BJ" to "229", "MU" to "230",
            "LR" to "231", "SL" to "232", "GH" to "233", "NG" to "234", "TD" to "235", "CF" to "236",
            "CM" to "237", "CV" to "238", "ST" to "239", "GQ" to "240", "GA" to "241", "CG" to "242",
            "CD" to "243", "AO" to "244", "GW" to "245", "IO" to "246", "AC" to "247", "SC" to "248",
            "SD" to "249", "RW" to "250", "ET" to "251", "SO" to "252", "DJ" to "253", "KE" to "254",
            "TZ" to "255", "UG" to "256", "BI" to "257", "MZ" to "258", "ZM" to "260", "MG" to "261",
            "RE" to "262", "YT" to "262", "TF" to "262", "ZW" to "263", "NA" to "264", "MW" to "265",
            "LS" to "266", "BW" to "267", "SZ" to "268", "KM" to "269", "ZA" to "27", "SH" to "290",
            "TA" to "290", "ER" to "291", "AW" to "297", "FO" to "298", "GL" to "299",
            // Zones 3 & 4: Europe
            "GR" to "30", "NL" to "31", "BE" to "32", "FR" to "33", "ES" to "34", "GI" to "350",
            "PT" to "351", "LU" to "352", "IE" to "353", "IS" to "354", "AL" to "355", "MT" to "356",
            "CY" to "357", "FI" to "358", "AX" to "358", "BG" to "359", "HU" to "36", "LT" to "370",
            "LV" to "371", "EE" to "372", "MD" to "373", "AM" to "374", "BY" to "375", "AD" to "376",
            "MC" to "377", "SM" to "378", "UA" to "380", "RS" to "381", "ME" to "382",
            "XK" to "383", "HR" to "385", "SI" to "386", "BA" to "387", "MK" to "389", "IT" to "39",
            "VA" to "39", "RO" to "40", "CH" to "41", "CZ" to "420", "SK" to "421", "LI" to "423",
            "AT" to "43", "GB" to "44", "GG" to "44", "IM" to "44", "JE" to "44", "DK" to "45",
            "SE" to "46", "NO" to "47", "SJ" to "47", "PL" to "48", "DE" to "49",
            // Zone 5: Latin America & Caribbean
            "FK" to "500", "GS" to "500", "BZ" to "501", "GT" to "502", "SV" to "503", "HN" to "504",
            "NI" to "505", "CR" to "506", "PA" to "507", "PM" to "508", "HT" to "509", "PE" to "51",
            "MX" to "52", "CU" to "53", "AR" to "54", "BR" to "55", "CL" to "56", "CO" to "57",
            "VE" to "58", "GP" to "590", "BL" to "590", "MF" to "590", "BO" to "591", "GY" to "592",
            "EC" to "593", "GF" to "594", "PY" to "595", "MQ" to "596", "SR" to "597", "UY" to "598",
            "CW" to "599", "BQ" to "599",
            // Zone 6: Southeast Asia & Oceania
            "MY" to "60", "AU" to "61", "CX" to "61", "CC" to "61", "ID" to "62", "PH" to "63",
            "NZ" to "64", "PN" to "64", "SG" to "65", "TH" to "66", "TL" to "670", "NF" to "672",
            "AQ" to "672", "BN" to "673", "NR" to "674", "PG" to "675", "TO" to "676", "SB" to "677",
            "VU" to "678", "FJ" to "679", "PW" to "680", "WF" to "681", "CK" to "682", "NU" to "683",
            "WS" to "685", "KI" to "686", "NC" to "687", "TV" to "688", "PF" to "689", "TK" to "690",
            "FM" to "691", "MH" to "692",
            // Zone 7: Russia & Kazakhstan
            "RU" to "7", "KZ" to "7",
            // Zone 8: East Asia
            "JP" to "81", "KR" to "82", "VN" to "84", "KP" to "850", "HK" to "852", "MO" to "853",
            "KH" to "855", "LA" to "856", "CN" to "86", "BD" to "880", "TW" to "886",
            // Zone 9: South, Central & West Asia
            "TR" to "90", "IN" to "91", "PK" to "92", "AF" to "93", "LK" to "94", "MM" to "95",
            "MV" to "960", "LB" to "961", "JO" to "962", "SY" to "963", "IQ" to "964", "KW" to "965",
            "SA" to "966", "YE" to "967", "OM" to "968", "PS" to "970", "AE" to "971", "IL" to "972",
            "BH" to "973", "QA" to "974", "BT" to "975", "MN" to "976", "NP" to "977", "IR" to "98",
            "TJ" to "992", "TM" to "993", "AZ" to "994", "GE" to "995", "KG" to "996", "UZ" to "998",
        )

        /**
         * Normalizes and SHA-256 hashes raw user identity inputs into a [FunnelIdentity].
         * Invalid or empty inputs are ignored (left null).
         */
        fun from(
            email: String? = null,
            phone: String? = null,
            firstName: String? = null,
            lastName: String? = null,
            dateOfBirth: String? = null,
            gender: String? = null,
            defaultCountryCode: String? = null,
        ): FunnelIdentity {
            val emailHash = email?.let(::normalizedEmail)?.let(::sha256)
            val phoneDigits = phone?.let { normalizedPhoneDigits(it, defaultCountryCode) }
            val phoneHash = phoneDigits?.let { sha256("+$it") }
            val phoneDigitsHash = phoneDigits?.let(::sha256)
            val firstNameHash = firstName?.let(::normalizedName)?.let(::sha256)
            val lastNameHash = lastName?.let(::normalizedName)?.let(::sha256)
            val dobHash = dateOfBirth?.let(::normalizedDateOfBirth)?.let(::sha256)
            val normalizedGender = gender?.let(::normalizedGender)
            return FunnelIdentity(
                emailHash = emailHash,
                phoneHash = phoneHash,
                phoneDigitsHash = phoneDigitsHash,
                firstNameHash = firstNameHash,
                lastNameHash = lastNameHash,
                dobHash = dobHash,
                gender = normalizedGender,
            )
        }

        internal fun normalizedEmail(value: String): String? {
            val normalized = value.trim().lowercase(Locale.ROOT)
            return normalized.ifEmpty { null }
        }

        internal fun normalizedPhoneDigits(value: String, defaultCountryCode: String? = null): String? {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return null

            val digitsBuilder = StringBuilder(trimmed.length)
            for (index in trimmed.indices) {
                val ch = trimmed[index]
                when {
                    ch in '0'..'9' -> digitsBuilder.append(ch)
                    ch == '+' -> if (index != 0) return null
                    ch.isWhitespace() || ch == '(' || ch == ')' || ch == '-' || ch == '.' || ch == '/' -> Unit
                    else -> return null
                }
            }

            val hasPlus = trimmed[0] == '+'
            val has00 = !hasPlus && trimmed.startsWith("00")
            var digits = digitsBuilder.toString()

            if (hasPlus || has00) {
                if (has00) digits = digits.drop(2)
                return digits.takeIf { it.length in 8..15 && it[0] != '0' }
            }

            if (digits.isEmpty()) return null

            val country = normalizeCountryCode(defaultCountryCode)
                ?: normalizeCountryCode(Locale.getDefault().country)
            val cc = country?.let(COUNTRY_CALLING_CODES::get)

            val combined = if (digits[0] == '0') {
                if (digits.startsWith("00")) return null
                if (cc == null) return null
                if (country in TRUNK_ZERO_PRESERVED_COUNTRIES) {
                    cc + digits
                } else {
                    cc + digits.substring(1)
                }
            } else {
                val noTrunkRange = country?.let(NO_TRUNK_PREFIX_LENGTHS::get)
                when {
                    cc == "1" && digits.length == 10 -> "1$digits"
                    noTrunkRange != null &&
                        cc != null &&
                        digits.length in noTrunkRange &&
                        !(digits.startsWith(cc) && digits.length >= cc.length + noTrunkRange.first) -> cc + digits
                    else -> digits
                }
            }

            return combined.takeIf { it.length in 8..15 && it[0] != '0' }
        }

        internal fun isExplicitInternationalPhone(value: String): Boolean {
            val trimmed = value.trim()
            return trimmed.startsWith("+") || trimmed.startsWith("00")
        }

        internal fun isPlausibleLocalPhone(value: String): Boolean {
            val trimmed = value.trim()
            if (trimmed.isEmpty() || trimmed[0] == '+' || trimmed.startsWith("00")) return false
            var digitCount = 0
            for (index in trimmed.indices) {
                val ch = trimmed[index]
                when {
                    ch in '0'..'9' -> digitCount += 1
                    ch.isWhitespace() || ch == '(' || ch == ')' || ch == '-' || ch == '.' || ch == '/' -> Unit
                    else -> return false
                }
            }
            return digitCount in 6..15
        }

        internal fun normalizeCountryCode(value: String?): String? {
            val trimmed = value?.trim() ?: return null
            if (trimmed.length != 2) return null
            if (!trimmed[0].isAsciiLetter() || !trimmed[1].isAsciiLetter()) return null
            return trimmed.uppercase(Locale.ROOT)
        }

        internal fun normalizedName(value: String): String? {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return null
            val nfc = Normalizer.normalize(trimmed, Normalizer.Form.NFC)
            val builder = StringBuilder(nfc.length)
            var lastBaseWasLatin = false
            var hasLetter = false
            var index = 0
            while (index < nfc.length) {
                val cp = nfc.codePointAt(index)
                index += Character.charCount(cp)
                val type = Character.getType(cp)
                when {
                    Character.isLetter(cp) -> {
                        hasLetter = true
                        if (isLatinCodePoint(cp)) {
                            lastBaseWasLatin = true
                            val decomposed = Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFD)
                            var dIdx = 0
                            while (dIdx < decomposed.length) {
                                val dcp = decomposed.codePointAt(dIdx)
                                dIdx += Character.charCount(dcp)
                                if (Character.getType(dcp) != Character.NON_SPACING_MARK.toInt()) {
                                    builder.appendCodePoint(dcp)
                                }
                            }
                        } else {
                            lastBaseWasLatin = false
                            builder.appendCodePoint(cp)
                        }
                    }
                    type == Character.NON_SPACING_MARK.toInt() -> {
                        if (!lastBaseWasLatin) {
                            builder.appendCodePoint(cp)
                        }
                    }
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                        type == Character.ENCLOSING_MARK.toInt() -> {
                        builder.appendCodePoint(cp)
                    }
                    else -> {
                        lastBaseWasLatin = false
                    }
                }
            }
            if (!hasLetter) return null
            val lowered = builder.toString().lowercase(Locale.ROOT)
            val result = Normalizer.normalize(lowered, Normalizer.Form.NFC)
            return result.ifEmpty { null }
        }

        private fun isLatinCodePoint(cp: Int): Boolean =
            cp in 0x0041..0x005A ||
                cp in 0x0061..0x007A ||
                cp in 0x00C0..0x00D6 ||
                cp in 0x00D8..0x00F6 ||
                cp in 0x00F8..0x02AF ||
                cp in 0x1D00..0x1DBF ||
                cp in 0x1E00..0x1EFF ||
                cp in 0x2C60..0x2C7F ||
                cp in 0xA720..0xA7FF ||
                cp in 0xAB30..0xAB6F ||
                cp in 0xFB00..0xFB06 ||
                cp in 0xFF21..0xFF3A ||
                cp in 0xFF41..0xFF5A ||
                cp in 0x10780..0x107BF ||
                cp in 0x1DF00..0x1DFFF

        internal fun normalizedDateOfBirth(value: String): String? {
            val trimmed = value.trim()
            val match = DOB_DASH.matchEntire(trimmed)
                ?: DOB_SLASH.matchEntire(trimmed)
                ?: DOB_COMPACT.matchEntire(trimmed)
                ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            if (year !in 1900..2100) return null
            val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
            return String.format(Locale.ROOT, "%04d%02d%02d", date.year, date.monthValue, date.dayOfMonth)
        }

        internal fun normalizedGender(value: String): String? = when (value.trim().lowercase(Locale.ROOT)) {
            "m", "male" -> "m"
            "f", "female" -> "f"
            else -> null
        }

        internal fun sha256(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            val hex = CharArray(digest.size * 2)
            for (i in digest.indices) {
                val b = digest[i].toInt() and 0xFF
                hex[i * 2] = HEX_DIGITS[b ushr 4]
                hex[i * 2 + 1] = HEX_DIGITS[b and 0x0F]
            }
            return String(hex)
        }

        internal fun decode(value: String?): FunnelIdentity? {
            if (value == null) return null
            val parts = value.split('\t')
            if (parts.size != 7) return null
            val emailHash = parts[0].validHashOrNull() ?: if (parts[0].isEmpty()) null else return null
            val phoneHash = parts[1].validHashOrNull() ?: if (parts[1].isEmpty()) null else return null
            val phoneDigitsHash = parts[2].validHashOrNull() ?: if (parts[2].isEmpty()) null else return null
            val firstNameHash = parts[3].validHashOrNull() ?: if (parts[3].isEmpty()) null else return null
            val lastNameHash = parts[4].validHashOrNull() ?: if (parts[4].isEmpty()) null else return null
            val dobHash = parts[5].validHashOrNull() ?: if (parts[5].isEmpty()) null else return null
            val gender = when (parts[6]) {
                "" -> null
                "m", "f" -> parts[6]
                else -> return null
            }
            return FunnelIdentity(
                emailHash = emailHash,
                phoneHash = phoneHash,
                phoneDigitsHash = phoneDigitsHash,
                firstNameHash = firstNameHash,
                lastNameHash = lastNameHash,
                dobHash = dobHash,
                gender = gender,
            ).takeUnless { it.isEmpty }
        }

        internal fun fromJsonObject(json: Map<*, *>?): FunnelIdentity? {
            if (json == null) return null
            val identity = FunnelIdentity(
                emailHash = (json["email_hash"] as? String)?.validHashOrNull(),
                phoneHash = (json["phone_hash"] as? String)?.validHashOrNull(),
                phoneDigitsHash = (json["phone_digits_hash"] as? String)?.validHashOrNull(),
                firstNameHash = (json["first_name_hash"] as? String)?.validHashOrNull(),
                lastNameHash = (json["last_name_hash"] as? String)?.validHashOrNull(),
                dobHash = (json["dob_hash"] as? String)?.validHashOrNull(),
                gender = (json["gender"] as? String)?.takeIf { it == "m" || it == "f" },
            )
            return identity.takeUnless { it.isEmpty }
        }

        private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'

        private fun String.validHashOrNull(): String? = takeIf { SHA256_HEX.matches(it) }

        private val HEX_DIGITS = "0123456789abcdef".toCharArray()
    }
}
