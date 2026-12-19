package lk.lifetrack.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The backup file itself (no Android code here, so it can be tested on a computer).
 * "LIFETRACK" + version + locked? + [salt + iv] + zipped values. A password locks it with AES-256.
 */
object BackupFile {
    private val MAGIC = "LIFETRACK".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val ROUNDS = 200_000
    private const val SALT = 16
    private const val IV = 12

    class WrongPassword : Exception()
    class NotABackup : Exception()
    class TooNew : Exception()

    class Content(val time: Long, val values: Map<String, Any>)

    fun write(time: Long, values: Map<String, Any?>, password: String): ByteArray {
        val packed = pack(time, values)
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(VERSION)
        if (password.isEmpty()) {
            out.write(0)
            out.write(packed)
        } else {
            out.write(1)
            val rnd = SecureRandom()
            val salt = ByteArray(SALT).also { rnd.nextBytes(it) }
            val iv = ByteArray(IV).also { rnd.nextBytes(it) }
            out.write(salt)
            out.write(iv)
            out.write(cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(packed))
        }
        return out.toByteArray()
    }

    /** True when the file needs a password. Throws when it is not a LifeTrack backup. */
    fun locked(file: ByteArray): Boolean {
        val n = MAGIC.size
        if (file.size < n + 2 || !file.copyOf(n).contentEquals(MAGIC)) throw NotABackup()
        if (file[n].toInt() > VERSION) throw TooNew()
        return file[n + 1].toInt() == 1
    }

    fun read(file: ByteArray, password: String): Content {
        val lock = locked(file)
        val start = MAGIC.size + 2
        if (!lock) return unpack(file.copyOfRange(start, file.size))
        if (file.size < start + SALT + IV) throw NotABackup()
        val salt = file.copyOfRange(start, start + SALT)
        val iv = file.copyOfRange(start + SALT, start + SALT + IV)
        val packed = try {
            cipher(Cipher.DECRYPT_MODE, password, salt, iv).doFinal(file, start + SALT + IV, file.size - start - SALT - IV)
        } catch (e: GeneralSecurityException) {
            throw WrongPassword()   // also when the file was damaged: the two look the same
        }
        return unpack(packed)
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        }
    }

    private fun pack(time: Long, values: Map<String, Any?>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { o ->
            val list = values.entries.filter { it.value != null }.sortedBy { it.key }
            o.writeLong(time)
            o.writeInt(list.size)
            for ((k, v) in list) {
                text(o, k)
                when (v) {
                    is Int -> { o.writeByte('i'.code); o.writeInt(v) }
                    is Long -> { o.writeByte('l'.code); o.writeLong(v) }
                    is Float -> { o.writeByte('f'.code); o.writeFloat(v) }
                    is Boolean -> { o.writeByte('b'.code); o.writeBoolean(v) }
                    is String -> { o.writeByte('s'.code); text(o, v) }
                    is Set<*> -> { o.writeByte('t'.code); o.writeInt(v.size); v.forEach { text(o, it as String) } }
                    else -> throw IllegalStateException("Unknown value type for $k")
                }
            }
        }
        return bytes.toByteArray()
    }

    private fun unpack(packed: ByteArray): Content = try {
        DataInputStream(GZIPInputStream(ByteArrayInputStream(packed))).use { i ->
            val time = i.readLong()
            val out = LinkedHashMap<String, Any>()
            repeat(i.readInt()) {
                val k = text(i)
                out[k] = when (i.readByte().toInt().toChar()) {
                    'i' -> i.readInt()
                    'l' -> i.readLong()
                    'f' -> i.readFloat()
                    'b' -> i.readBoolean()
                    's' -> text(i)
                    't' -> { val n = i.readInt(); (0 until n).map { text(i) }.toSet() }
                    else -> throw NotABackup()
                }
            }
            i.read()   // reach the end, so the zip check sum is tested
            Content(time, out)
        }
    } catch (e: java.io.IOException) {
        throw NotABackup()   // cut short or damaged
    }

    private fun text(o: DataOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        o.writeInt(b.size)
        o.write(b)
    }

    private fun text(i: DataInputStream): String {
        val n = i.readInt()
        if (n < 0 || n > 64_000_000) throw NotABackup()
        return String(ByteArray(n).also { i.readFully(it) }, Charsets.UTF_8)
    }
}
