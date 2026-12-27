package br.com.singularidade

data class Weather(val condition: String, val temperature: Double, val humidity: Int?) {
    val label: String
        get() = when (condition) {
            "sunny" -> "Ensolarado"
            "clear-night" -> "Céu limpo"
            "partlycloudy" -> "Parcialmente nublado"
            "cloudy" -> "Nublado"
            "rainy" -> "Chuva"
            "pouring" -> "Chuva forte"
            "lightning", "lightning-rainy" -> "Trovoadas"
            "fog" -> "Neblina"
            "windy", "windy-variant" -> "Ventando"
            "snowy", "snowy-rainy" -> "Neve"
            "hail" -> "Granizo"
            else -> "Tempo instável"
        }
}
