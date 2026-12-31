package com.hermes.mobile.network

/** Pure semantic-version gate for plugin capabilities (JVM-testable). */
object PluginVersion {
    private fun parts(version: String): List<Int>? {
        val core = version.trim().removePrefix("v").substringBefore('-').substringBefore('+')
        if (core.isBlank()) return null
        val nums = core.split('.').map { it.toIntOrNull() ?: return null }
        if (nums.isEmpty()) return null
        return nums
    }

    fun atLeast(version: String?, minimum: String): Boolean {
        val have = parts(version ?: return false) ?: return false
        val need = parts(minimum) ?: return false
        val size = maxOf(have.size, need.size)
        for (i in 0 until size) {
            val a = have.getOrElse(i) { 0 }
            val b = need.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return true
    }
}
