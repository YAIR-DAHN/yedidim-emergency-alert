package il.volunteer.alert.core

/** Prints the default config as JSON (used to regenerate spec/default-config.json). */
object DumpDefaults {
    @JvmStatic
    fun main(args: Array<String>) = println(ConfigCodec.encode(Defaults.config()))
}
