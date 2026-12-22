package com.mejoresiagratis.smartpdf.core

/**
 * Fichas de formularios conocidos: qué apartados hacen falta en cada caso. Sirven sin IA.
 *
 * Una ficha vale solo para la versión exacta del PDF con la que se hizo ([hash]); con cualquier
 * otra no se aplica. No lleva el PDF ni sus campos, solo en qué franja de la página está cada
 * apartado y la frase del formulario que dice cuándo se rellena.
 */
data class Ficha(
    /** SHA-256 del PDF. */
    val hash: String,
    val name: String,
    val questions: List<Question>,
    val rules: List<Section>,
    /**
     * El PDF tiene texto y las frases se han encontrado en él palabra por palabra. Si es una
     * imagen no se puede comprobar así, y hace falta que la revise una persona.
     */
    val quotesInText: Boolean,
    /** Día en que la revisó una persona. Vacío: sin revisar. */
    val reviewedOn: String = "",
) {
    /** Franja de una página (desde 0), en puntos y contando desde arriba. */
    data class Band(val page: Int, val top: Float, val bottom: Float) {
        operator fun contains(b: Box) = b.page == page && b.cy >= top && b.cy < bottom
    }

    data class Section(val bands: List<Band>, val anyOf: List<String>, val quote: String) {
        constructor(band: Band, anyOf: List<String>, quote: String) : this(listOf(band), anyOf, quote)
    }

    fun guideFor(fields: List<FormField>): FormGuide {
        val source = when {
            quotesInText -> RuleSource.PDF
            reviewedOn.isNotBlank() -> RuleSource.REVIEWED
            else -> RuleSource.AI
        }
        return FormGuide(
            questions,
            rules.map { r -> Rule(fields.filter { f -> r.bands.any { f.box in it } }.map { it.id }, r.anyOf, r.quote, source) },
            reviewedOn,
        )
    }
}

object Fichas {

    private const val T = FormGuide.PROCEDURE
    private const val REPRESENTATIVE = "Rellenar sólo en el caso de ser persona distinta del solicitante"
    private val representative = Question("representante", "¿Presenta la solicitud otra persona en nombre de quien la pide?")

    /** Extranjería: el apartado del representante lleva una nota que dice cuándo se rellena. */
    private fun onlyRepresentative(hash: String, name: String, band: Ficha.Band) = Ficha(
        hash, name, listOf(representative),
        listOf(Ficha.Section(band, listOf(representative.id), REPRESENTATIVE)), quotesInText = true,
    )

    val all: List<Ficha> = listOf(
        onlyRepresentative(
            "2defc88df4530464a4dd24e4cad394dff952f60764eb395db95af7fe29d35ed2",
            "EX-15, NIE y certificados", Ficha.Band(0, 397f, 487f),
        ),
        onlyRepresentative(
            "9bf1eb5513e5233761264b1b7154496f95987fb826cb3b8d30a79215496eba03",
            "EX-17, tarjeta de identidad de extranjero", Ficha.Band(0, 424f, 514f),
        ),
        onlyRepresentative(
            "68b36df63875b4a9403d1a08088a1d7d9b2463a902f511ce9a8269858056c2e8",
            "EX-18, registro de ciudadano de la UE", Ficha.Band(0, 424f, 514f),
        ),
        Ficha(
            hash = "b690598b328909bd8352e6e4fcb29df24779e3062d3c8d645b5376e909911550",
            name = "EX-10, residencia por circunstancias excepcionales",
            questions = listOf(
                Question("familiar", "Arraigo familiar", T),
                Question("sociolaboral", "Arraigo sociolaboral", T),
                Question("socioformativo", "Arraigo socioformativo", T),
                Question("otro", "Otro supuesto (arraigo social, razones humanitarias…)", T),
                representative,
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 382f, 544f), listOf("familiar"), "SÓLO EN CASO DE ARRAIGO FAMILIAR"),
                Ficha.Section(Ficha.Band(0, 578f, 670f), listOf(representative.id), REPRESENTATIVE),
                Ficha.Section(Ficha.Band(1, 65f, 190f), listOf("sociolaboral"), "SOLO EN CASO DE ARRAIGO SOCIOLABORAL"),
                Ficha.Section(Ficha.Band(1, 235f, 576f), listOf("socioformativo"), "SÓLO EN CASO DE ARRAIGO SOCIOFORMATIVO"),
            ),
            quotesInText = false,
            reviewedOn = "22-12-2026",
        ),
        Ficha(
            hash = "df811dfa27cb1cc4405b37eaeeacc0dd38deb86de9acfbe6203e5dc47a673292",
            name = "TA.2/S-0138, empleados de hogar",
            questions = listOf(
                Question("alta", "Alta", T),
                Question("baja", "Baja", T),
                Question("variacion", "Variación de datos", T),
                Question("sustitucion", "¿Es un contrato de sustitución?"),
                Question("titular", "¿La cuenta bancaria está a nombre de otra persona, no de quien emplea?"),
                Question("domicilio", "¿Quieres las notificaciones en un domicilio distinto del de quien emplea?"),
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 345f, 359f), listOf("baja", "variacion"), "CAUSA DE LA BAJA/VARIACIÓN DE DATOS"),
                Ficha.Section(Ficha.Band(0, 360f, 376f), listOf("baja"), "Cuando se trate de una solicitud de baja, se deberá anotar"),
                Ficha.Section(
                    listOf(Ficha.Band(0, 550f, 569f), Ficha.Band(0, 598f, 648f), Ficha.Band(1, 85f, 106f), Ficha.Band(1, 306f, 328f)),
                    listOf("alta", "variacion"), "Se cumplimentará en las solicitudes de alta o de variaciones de datos",
                ),
                Ficha.Section(Ficha.Band(0, 569f, 585f), listOf("sustitucion"), "En el caso de haber anotado un contrato de sustitución"),
                Ficha.Section(Ficha.Band(0, 665f, 770f), listOf("alta"), "Se cumplimentará en las solicitudes de alta"),
                Ficha.Section(
                    Ficha.Band(1, 112f, 230f), listOf("titular"),
                    "En el supuesto de que el titular de la cuenta bancaria sea distinto de la persona empleadora",
                ),
                Ficha.Section(Ficha.Band(1, 388f, 428f), listOf("domicilio"), "En caso de haber seleccionado “otro domicilio”, indique cuál"),
            ),
            quotesInText = true,
        ),
    )

    fun find(hash: String): Ficha? = all.firstOrNull { it.hash == hash }

    /** Pone la ficha del formulario, si la hay. Va por delante de lo que propusiera la IA. */
    fun apply(schema: FormSchema): FormSchema = find(schema.pdfHash)?.let { schema.copy(guide = it.guideFor(schema.visible)) } ?: schema
}
