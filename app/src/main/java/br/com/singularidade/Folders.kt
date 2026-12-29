package br.com.singularidade

/** Pasta da gaveta; [apps] são os identificadores dos apps (um app fica em uma só pasta). */
data class Folder(val name: String, val apps: List<String>)

object Folders {
    /** Coloca o app na pasta [name], criando-a se preciso, e o tira das outras. */
    fun add(folders: List<Folder>, name: String, app: String): List<Folder> {
        val wanted = name.trim()
        if (wanted.isEmpty()) return folders
        val target = folders.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.name ?: wanted
        val cleaned = folders.map { it.copy(apps = it.apps - app) }
        val result = if (cleaned.any { it.name == target }) {
            cleaned.map { if (it.name == target) it.copy(apps = it.apps + app) else it }
        } else cleaned + Folder(target, listOf(app))
        return result.filter { it.apps.isNotEmpty() }
    }

    fun addAll(folders: List<Folder>, name: String, apps: Collection<String>) =
        apps.fold(folders) { list, app -> add(list, name, app) }

    /** "Nova pasta", "Nova pasta 2"... sem repetir um nome existente. */
    fun freshName(folders: List<Folder>): String =
        generateSequence(1) { it + 1 }
            .map { if (it == 1) "Nova pasta" else "Nova pasta $it" }
            .first { name -> folders.none { it.name.equals(name, ignoreCase = true) } }

    fun remove(folders: List<Folder>, app: String) =
        folders.map { it.copy(apps = it.apps - app) }.filter { it.apps.isNotEmpty() }

    /** Renomear para o nome de outra pasta junta as duas. */
    fun rename(folders: List<Folder>, old: String, new: String): List<Folder> {
        val apps = folders.firstOrNull { it.name == old }?.apps ?: return folders
        if (new.trim().isEmpty() || new.trim() == old) return folders
        val others = folders.filter { it.name != old }
        val same = others.firstOrNull { it.name.equals(new.trim(), ignoreCase = true) }
            ?: return folders.map { if (it.name == old) it.copy(name = new.trim()) else it }
        return others.map { if (it === same) it.copy(apps = it.apps + apps) else it }
    }

    fun delete(folders: List<Folder>, name: String) = folders.filter { it.name != name }
}
