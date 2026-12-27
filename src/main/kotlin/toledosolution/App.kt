package toledosolution

import java.util.Properties

/** The name and version of the app. Both come from gradle.properties, the only place to change them. */
object App {
    private val properties = Properties().apply { App::class.java.getResourceAsStream("/app.properties")!!.reader().use(::load) }

    val name: String = properties.getProperty("name")
    val version: String = properties.getProperty("version")
}
