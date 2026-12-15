package io.monco.garagem.rules

/**
 * Plano para o Mégane Sport Tourer 1.3 TCe 140 (H5H), ajustado a uso severo
 * (muitas viagens curtas). Confirma os valores no plano oficial do carro
 * (My Renault / oficina pelo VIN) e altera aqui se for preciso.
 */
enum class Category(val label: String) {
    MECANICA("Mecânica"),
    LEGAL("Documentos"),
    VERIFICAR("Verificações"),
    CUIDADOS("Pintura e plásticos"),
}

enum class Special { NONE, IPO, IUC }

data class TaskDef(
    val id: String,
    val name: String,
    val category: Category,
    /** Intervalo em km (null = só por tempo). */
    val km: Int? = null,
    /** Intervalo em dias (null = só por km). */
    val days: Int? = null,
    val note: String = "",
    val special: Special = Special.NONE,
    /** Verificar antes de arrancar: avisa logo ao ligar ao carro. */
    val beforeTrip: Boolean = false,
)

object Plan {
    val tasks: List<TaskDef> = listOf(
        // --- Mecânica ---
        TaskDef(
            "oleo", "Óleo e filtro de óleo", Category.MECANICA, km = 15_000, days = 365,
            note = "Uso severo (viagens curtas). Óleo com a norma Renault do manual (normalmente RN17).",
        ),
        TaskDef(
            "travoes_insp", "Verificar travões, suspensão e escape", Category.MECANICA, km = 15_000, days = 365,
            note = "Pastilhas, discos, fugas e folgas. Aproveitar a mudança de óleo.",
        ),
        TaskDef(
            "habitaculo", "Filtro do habitáculo (pólen)", Category.MECANICA, km = 30_000, days = 730,
        ),
        TaskDef(
            "filtro_ar", "Filtro de ar", Category.MECANICA, km = 30_000, days = 730,
        ),
        TaskDef(
            "velas", "Velas de ignição", Category.MECANICA, km = 30_000,
            note = "Turbo de injeção direta: não esticar o intervalo. Confirmar no plano oficial.",
        ),
        TaskDef(
            "oleo_travoes", "Óleo dos travões", Category.MECANICA, days = 730,
            note = "Absorve humidade com o tempo, independentemente dos km.",
        ),
        TaskDef(
            "refrigeracao", "Líquido de refrigeração", Category.MECANICA, km = 90_000, days = 1095,
            note = "Confirmar no plano oficial.",
        ),
        TaskDef(
            "correia_acess", "Correia de acessórios", Category.MECANICA, km = 120_000,
            note = "A distribuição é por corrente (sem troca programada). Ruído metálico a frio = mandar ver.",
        ),
        TaskDef(
            "escovas", "Escovas limpa-vidros", Category.MECANICA, days = 365,
        ),

        // --- Documentos ---
        TaskDef(
            "ipo", "Inspeção periódica (IPO)", Category.LEGAL, special = Special.IPO,
            note = "Ligeiros: 4 anos após a matrícula, depois de 2 em 2 até aos 8, depois todos os anos.",
        ),
        TaskDef(
            "iuc", "IUC", Category.LEGAL, special = Special.IUC,
            note = "Paga-se todos os anos no mês da matrícula.",
        ),

        // --- Verificações rápidas ---
        TaskDef(
            "nivel_oleo", "Nível do óleo", Category.VERIFICAR, days = 30,
            note = "Carro frio e em terreno plano — ideal antes de arrancar.",
            beforeTrip = true,
        ),
        TaskDef(
            "pneus", "Pressão dos pneus (e suplente)", Category.VERIFICAR, days = 30,
            note = "Com os pneus frios, antes de fazer quilómetros.",
            beforeTrip = true,
        ),
        TaskDef(
            "calhas", "Limpar calhas de escoamento do para-brisas", Category.VERIFICAR, days = 365,
            note = "Folhas entupidas metem água no habitáculo.",
        ),

        // --- Pintura e plásticos (carro na rua) ---
        TaskDef(
            "lavagem", "Lavagem", Category.CUIDADOS, days = 14,
            note = "À mão ou programa sem escovas. Excrementos e resina: tirar logo.",
        ),
        TaskDef(
            "cera", "Cera ou selante na pintura", Category.CUIDADOS, days = 90,
        ),
        TaskDef(
            "plasticos_ext", "Protetor UV nos plásticos exteriores", Category.CUIDADOS, days = 45,
            note = "Para-choques e cavas das rodas, para não ficarem cinzentos.",
        ),
        TaskDef(
            "interior", "Tablier e plásticos interiores", Category.CUIDADOS, days = 60,
            note = "Produto mate, sem silicone brilhante.",
        ),
        TaskDef(
            "borrachas", "Tratar borrachas das portas", Category.CUIDADOS, days = 365,
            note = "Antes do inverno, para não colarem nem rachar.",
        ),
        TaskDef(
            "farois", "Verificar faróis (amarelecimento)", Category.CUIDADOS, days = 365,
        ),
    )

    fun byId(id: String): TaskDef? = tasks.firstOrNull { it.id == id }
}
