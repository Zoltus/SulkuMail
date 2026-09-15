package fi.sulku.hytale.sulkumail

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
