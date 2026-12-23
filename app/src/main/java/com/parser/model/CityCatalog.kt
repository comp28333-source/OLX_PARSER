package com.parser.model

data class CityOption(val name: String, val slug: String)

object CityCatalog {
    val cities = listOf(
        CityOption("Чернигов (Черниговская обл.)", "chernigov"),
        CityOption("Вся Черниговская область", "chernigovskaya-oblast"),
        CityOption("Киев", "kiev"),
        CityOption("Вся Киевская область", "kievskaya-oblast"),
        CityOption("Харьков", "kharkov"),
        CityOption("Днепр", "dnepr"),
        CityOption("Одесса", "odessa"),
        CityOption("Львов", "lvov"),
        CityOption("Запорожье", "zaporozhe"),
        CityOption("Полтава", "poltava"),
        CityOption("Сумы", "sumy"),
        CityOption("Винница", "vinnitsa"),
        CityOption("Житомир", "zhitomir"),
        CityOption("Черкассы", "cherkassy"),
        CityOption("Николаев", "nikolaev"),
        CityOption("Хмельницкий", "khmelnitskiy"),
        CityOption("Ровно", "rovno"),
        CityOption("Кропивницкий", "kropivnitskiy"),
        CityOption("Тернополь", "ternopol"),
        CityOption("Луцк", "lutsk"),
        CityOption("Ивано-Франковск", "ivano-frankovsk"),
        CityOption("Ужгород", "uzhgorod"),
        CityOption("Черновцы", "chernovtsy"),
        CityOption("Вся Украина (без города)", "")
    )

    fun displayName(slug: String): String {
        val clean = slug.trim().lowercase()
        return cities.firstOrNull { it.slug == clean }?.name
            ?: if (clean.isEmpty()) "Вся Украина" else slug
    }
}
