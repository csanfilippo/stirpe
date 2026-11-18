package it.csanfilippo.stirpe

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform