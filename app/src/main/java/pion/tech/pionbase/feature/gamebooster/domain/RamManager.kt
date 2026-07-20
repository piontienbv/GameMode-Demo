package pion.tech.pionbase.feature.gamebooster.domain

interface RamManager {
    suspend fun clearMemory(whitelist: List<String>): Long
}
