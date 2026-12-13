package fi.sulku.sulkumail

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
