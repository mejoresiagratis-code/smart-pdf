package com.mejoresiagratis.smartpdf.core

/**
 * Fichas de formularios conocidos: qué apartados hacen falta en cada caso. Sirven sin IA.
 *
 * Una ficha vale solo para la versión exacta del PDF con la que se hizo ([hash]); con cualquier
 * otra no se aplica. No lleva el PDF ni sus campos, solo en qué franja de la página está cada
 * apartado y la frase del formulario que dice cuándo se rellena.
 *
 * De algunos formularios circulan muchas copias distintas. Esas fichas van sin [hash]: se reconocen
 * por el texto y los apartados se buscan por sus frases ([Between]). Si falta una sola, no se aplica.
 */
data class Ficha(
    /** SHA-256 del PDF, o vacío si se reconoce por el texto. */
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
    /** Lo que rellena la oficina. */
    val office: List<Band> = emptyList(),
    /** Frases que identifican el formulario cuando no hay [hash]. */
    val title: List<String> = emptyList(),
) {
    /** Franja de una página (desde 0), en puntos y contando desde arriba. */
    data class Band(
        val page: Int, val top: Float, val bottom: Float,
        val left: Float = 0f, val right: Float = Float.MAX_VALUE,
    ) {
        operator fun contains(b: Box) = b.page == page && b.cy >= top && b.cy < bottom && b.cx >= left && b.cx < right
    }

    /** Desde la línea que dice [from] hasta la que dice [to]. */
    data class Between(val from: String, val to: String)

    data class Section(
        val bands: List<Band>,
        val anyOf: List<String>,
        val quote: String,
        val between: Between? = null,
        /** Falso si el formulario no lo dice con una frase: la app avisa de que no se ha podido comprobar. */
        val stated: Boolean = true,
    ) {
        constructor(band: Band, anyOf: List<String>, quote: String) : this(listOf(band), anyOf, quote)
        constructor(between: Between, anyOf: List<String>, quote: String) : this(emptyList(), anyOf, quote, between)
    }

    /** La misma ficha con cada apartado en su franja de este PDF. null si no es este formulario. */
    fun locate(printed: List<Printed>): Ficha? {
        if (title.isEmpty()) return null
        val page = PrintedText(printed)
        if ((title + rules.map { it.quote }).any { page.find(it) == null }) return null
        return copy(rules = rules.map { r ->
            val between = r.between ?: return@map r
            val from = page.find(between.from) ?: return null
            val to = page.find(between.to) ?: return null
            if (from.page != to.page || to.y <= from.y) return null
            // La casilla suele ser algo más alta que su línea.
            r.copy(bands = listOf(Band(from.page, from.y - LINE_MARGIN, to.y - LINE_MARGIN)))
        })
    }

    fun guideFor(fields: List<FormField>): FormGuide {
        val source = when {
            quotesInText -> RuleSource.PDF
            reviewedOn.isNotBlank() -> RuleSource.REVIEWED
            else -> RuleSource.AI
        }
        return FormGuide(
            questions,
            rules.map { r -> Rule(fields.filter { f -> r.bands.any { f.box in it } }.map { it.id }, r.anyOf, r.quote, if (r.stated) source else RuleSource.AI) },
            reviewedOn,
        )
    }

    private companion object {
        const val LINE_MARGIN = 5f
    }
}

/** Una palabra impresa en el PDF y dónde está. */
data class Printed(val text: String, val box: Box)

/** Busca frases en el texto impreso, sin fijarse en espacios, tildes ni signos. */
class PrintedText(words: List<Printed>) {
    private val starts = mutableListOf<Pair<Int, Box>>()
    private val all = buildString {
        for (w in words) {
            val t = plain(w.text)
            if (t.isNotEmpty()) { starts += length to w.box; append(t) }
        }
    }

    /** Dónde empieza la frase, o null. */
    fun find(phrase: String): Box? {
        val p = plain(phrase)
        if (p.isEmpty()) return null
        var at = all.indexOf(p)
        while (at >= 0) {
            val i = starts.binarySearchBy(at) { it.first }
            if (i >= 0) return starts[i].second
            at = all.indexOf(p, at + 1)
        }
        return null
    }

    private fun plain(t: String) = Normalize.stripAccents(t).lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
}

object Fichas {

    private const val T = FormGuide.PROCEDURE
    private const val REPRESENTATIVE = "Rellenar sólo en el caso de ser persona distinta del solicitante"
    private const val HOW_MANY = "¿Cuántas personas se inscriben en esta hoja?"
    private const val HOW_MANY_CHILDREN = "¿Cuántos hijos tienes a tu cargo menores de 26 años, con discapacidad del 33 % o más, o en acogida?"
    private const val EACH_PERSON = "datos que corresponden a cada una de las personas que"
    private const val DEPENDENT_CHILDREN = "Incluir únicamente los hijos/as, que conviviendo o no, estén a su cargo"
    private val PEOPLE = listOf(1 to "Una", 2 to "Dos", 3 to "Tres", 4 to "Cuatro")
    private val CHILDREN = listOf(0 to "Ninguno", 1 to "Uno", 2 to "Dos", 3 to "Tres", 4 to "Cuatro o más")

    /** El impreso repite la hoja para el interesado: la misma franja en las dos páginas. */
    private fun copies(a: Int, b: Int, band: Ficha.Band) = listOf(band.copy(page = a), band.copy(page = b))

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
            hash = "4e76cb2671560882762ffbc5268d3ae6a156c55de48bef8d65951aca89717bca",
            name = "EX-07, residencia y trabajo por cuenta propia",
            questions = listOf(
                Question("inicial", "Autorización inicial", T),
                Question("renovacion", "Renovación", T),
                Question("ampliacion", "Ampliar a otras comunidades autónomas", T),
                Question("sociedad", "¿La actividad la lleva una sociedad (persona jurídica)?"),
                Question("legal", "¿Actúa por la persona extranjera un representante legal (padre, madre, tutor…)?"),
                representative,
                Question("notificaciones", "¿Quieres las notificaciones en un domicilio distinto del de quien la pide?"),
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 310f, 325f), listOf("legal"), "Representante legal, en su caso"),
                Ficha.Section(Ficha.Band(0, 389f, 406f, right = 450f), listOf("sociedad"), "Rellenar en caso de constituirse en persona jurídica"),
                Ficha.Section(Ficha.Band(0, 523f, 608f), listOf(representative.id), REPRESENTATIVE),
                Ficha.Section(
                    Ficha.Band(0, 654f, 722f), listOf("notificaciones"),
                    "se indiquen en el apartado “domicilio a efectos de notificaciones” o, en su defecto, al solicitante",
                ),
                Ficha.Section(Ficha.Band(1, 124f, 162f), listOf("inicial"), "Supuesto general de residente fuera de España (art. 85)"),
                Ficha.Section(Ficha.Band(1, 207f, 245f), listOf("renovacion"), "Titular de autorización de residencia temporal y trabajo cuenta propia Inicial/Renovada"),
                Ficha.Section(Ficha.Band(1, 289f, 299f), listOf("ampliacion"), "Misma actividad en varias Comunidades Autónomas"),
            ),
            quotesInText = true,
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
        Ficha(
            hash = "d1986aa906471e068532c9d0b7da1878cbcb801d8bf3d7f2b0366cb51d36a55e",
            name = "Recurso de reposición de la Agencia Tributaria",
            questions = listOf(
                Question("representante", "¿Presenta el recurso otra persona en nombre de quien recurre?"),
                Question("notificaciones", "¿Quieres las notificaciones en una dirección distinta de la de quien recurre?"),
                Question("hojas", "¿Vas a añadir hojas adicionales?"),
                Question("suspension", "¿Pides también que se suspenda la ejecución, ofreciendo una garantía?"),
            ),
            rules = listOf(
                // El impreso solo pone el título del apartado, de lado: no hay frase en la que apoyarse.
                Ficha.Section(copies(0, 1, Ficha.Band(0, 230f, 308f, right = 372f)), listOf("representante"), "", stated = false),
                Ficha.Section(copies(0, 1, Ficha.Band(0, 150f, 308f, left = 392f)), listOf("notificaciones"), "", stated = false),
                Ficha.Section(
                    copies(0, 1, Ficha.Band(0, 718f, 740f)) + copies(2, 3, Ficha.Band(2, 376f, 394f)),
                    listOf("hojas"), "Si no tiene espacio suficiente, indique el número de Hojas Adicionales",
                ),
                Ficha.Section(
                    copies(2, 3, Ficha.Band(2, 505f, 720f)), listOf("suspension"),
                    "Al mismo tiempo se solicita la SUSPENSION DE LA EJECUCIÓN del acto administrativo",
                ),
            ),
            quotesInText = true,
        ),
        Ficha(
            hash = "440b31c6583bbc501b450f008c49da21185a7b056c18a3220eb2a68d79b16301",
            name = "H-100, devolución a herederos",
            questions = listOf(Question("transferencia", "¿Quieres cobrar por transferencia?")),
            rules = listOf(Ficha.Section(Ficha.Band(0, 698f, 720f, left = 170f), listOf("transferencia"), "Transferencia bancaria a la cuenta")),
            quotesInText = true,
            office = listOf(Ficha.Band(0, 140f, 160f, left = 365f)),
        ),
        Ficha(
            hash = "be958710a57220a30abaddb8cd960db6077ddcb0cfd983e52ed1cb80a53aa83f",
            name = "Hoja padronal",
            questions = PEOPLE.map { Question("personas${it.first}", it.second, HOW_MANY) } + listOf(
                Question("traslado", "¿Te empadronas porque vienes de otro municipio o de otro país?"),
                Question("empadronados", "¿Ya hay otras personas empadronadas en la vivienda?"),
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 178f, 212f, left = 630f), listOf("traslado"), "Si se trata de un cambio de residencia, indique"),
                Ficha.Section(Ficha.Band(0, 215f, 294f), listOf("personas2", "personas3", "personas4"), EACH_PERSON),
                Ficha.Section(Ficha.Band(0, 294f, 373f), listOf("personas3", "personas4"), EACH_PERSON),
                Ficha.Section(Ficha.Band(0, 373f, 452f), listOf("personas4"), EACH_PERSON),
                Ficha.Section(
                    Ficha.Band(0, 455f, 490f, right = 345f), listOf("empadronados"),
                    "Este apartado se cumplimentará cuando en la vivienda figuren",
                ),
            ),
            quotesInText = true,
            office = listOf(Ficha.Band(0, 70f, 136f, left = 628f), Ficha.Band(0, 515f, 565f, left = 655f)),
        ),
        Ficha(
            hash = "acacc175b3b63487a9b9172bbcaca7824c20ddcf29885b212df4753f394ca506",
            name = "TA.0521/8, autónomos económicamente dependientes",
            questions = listOf(
                Question("alta", "Alta", T),
                Question("baja", "Baja", T),
                Question("variacion", "Variación de datos", T),
                representative,
                Question("red", "¿Lo tramita un profesional autorizado del Sistema RED?"),
                Question("domicilio", "¿Quieres las notificaciones en un domicilio que no sea el tuyo ni el de la actividad?"),
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 304f, 323f), listOf("baja", "variacion"), "CAUSA DE LA BAJA / VARIACIÓN DE DATOS"),
                Ficha.Section(Ficha.Band(0, 570f, 608f, right = 312f), listOf(representative.id), "DATOS RELATIVOS AL REPRESENTANTE"),
                Ficha.Section(Ficha.Band(0, 570f, 608f, left = 312f), listOf("red"), "DATOS RELATIVOS AL AUTORIZADO DEL SISTEMA RED"),
                Ficha.Section(Ficha.Band(0, 630f, 688f), listOf("domicilio"), "A EFECTOS DE NOTIFICACIONES SEÑALA COMO DOMICILIO PREFERENTE"),
                Ficha.Section(Ficha.Band(1, 268f, 286f), listOf("variacion"), "DATO DEL QUE SE SOLICITA LA VARIACIÓN"),
            ),
            quotesInText = true,
            office = listOf(Ficha.Band(0, 755f, 792f, left = 318f), Ficha.Band(1, 565f, 645f)),
        ),
        Ficha(
            hash = "22e645c7dc08395e96651fd8e7d326d8701761efa3fd2581ff866a059930b485",
            name = "Subsidio de desempleo del Instituto Social de la Marina",
            questions = listOf(
                Question("notificaciones", "¿Quieres las notificaciones en una dirección distinta de la tuya?"),
                Question("pareja", "¿Tienes cónyuge o pareja de hecho, o hijos en común con otra persona?"),
            ) + CHILDREN.map { Question("hijos${it.first}", it.second, HOW_MANY_CHILDREN) },
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 420f, 458f), listOf("notificaciones"), "Solo si es distinto del indicado anteriormente"),
                Ficha.Section(
                    Ficha.Band(1, 86f, 204f), listOf("pareja"),
                    "Datos y rentas del cónyuge o pareja de hecho o del otro progenitor cuando existan hijos/as en común",
                ),
                Ficha.Section(Ficha.Band(1, 270f, 575f, right = 261f), listOf("hijos1", "hijos2", "hijos3", "hijos4"), DEPENDENT_CHILDREN),
                Ficha.Section(Ficha.Band(1, 270f, 575f, 261f, 360f), listOf("hijos2", "hijos3", "hijos4"), DEPENDENT_CHILDREN),
                Ficha.Section(Ficha.Band(1, 270f, 575f, 360f, 460f), listOf("hijos3", "hijos4"), DEPENDENT_CHILDREN),
                Ficha.Section(Ficha.Band(1, 270f, 575f, 460f), listOf("hijos4"), DEPENDENT_CHILDREN),
            ),
            quotesInText = true,
            office = listOf(Ficha.Band(0, 228f, 248f), Ficha.Band(2, 300f, 780f), Ficha.Band(3, 335f, 428f, left = 294f)),
        ),
        Ficha(
            hash = "",
            name = "Modelo 145",
            title = listOf("Retenciones sobre rendimientos del trabajo", "Comunicación de datos al pagador"),
            questions = listOf(
                Question("conyuge", "¿Tienes cónyuge, sin separación legal, que gane 1.500 euros al año o menos?"),
                Question("traslado", "¿Has cambiado de municipio por aceptar este trabajo, estando antes en paro?"),
                Question("hijos", "¿Viven contigo hijos o descendientes menores de 25 años, o mayores con discapacidad, que ganen 8.000 euros al año o menos?"),
                Question("ascendientes", "¿Viven contigo padres o abuelos mayores de 65 años, o con discapacidad, que ganen 8.000 euros al año o menos?"),
                Question("pensiones", "¿Pagas por decisión judicial una pensión a tu cónyuge o alimentos a tus hijos?"),
            ),
            rules = listOf(
                Ficha.Section(
                    Ficha.Between("NIF del cónyuge", "Situación familiar distinta de las dos anteriores"), listOf("conyuge"),
                    "si ha marcado la casilla 2, deberá consignar en esta casilla el NIF de su cónyuge",
                ),
                Ficha.Section(
                    Ficha.Between("el traslado de su residencia habitual", "Obtención de rendimientos con período"), listOf("traslado"),
                    "el traslado de su residencia habitual a un nuevo municipio, indique la fecha de dicho traslado",
                ),
                Ficha.Section(
                    Ficha.Between("Datos de los hijos o descendientes menores de 25 años", "Datos de los ascendientes mayores de 65 años"),
                    listOf("hijos"), "Datos de los hijos o descendientes menores de 25 años",
                ),
                Ficha.Section(
                    Ficha.Between("Datos de los ascendientes mayores de 65 años", "Pensiones compensatorias en favor del cónyuge"),
                    listOf("ascendientes"), "Datos de los ascendientes mayores de 65 años",
                ),
                Ficha.Section(
                    Ficha.Between("Pensiones compensatorias en favor del cónyuge", "Si está Vd. efectuando pagos por préstamos"),
                    listOf("pensiones"), "Importe anual que está Vd. obligado a satisfacer por resolución judicial",
                ),
            ),
            quotesInText = true,
        ),
    )

    fun find(hash: String): Ficha? = all.firstOrNull { it.hash.isNotEmpty() && it.hash == hash }

    /**
     * Pone la ficha del formulario, si la hay. Va por delante de lo que propusiera la IA. Sin el texto
     * [printed] solo se busca por la huella del PDF.
     */
    fun apply(schema: FormSchema, printed: List<Printed> = emptyList()): FormSchema {
        val ficha = find(schema.pdfHash) ?: all.firstNotNullOfOrNull { it.locate(printed) } ?: return schema
        val marked = schema.copy(fields = schema.fields.map { f -> if (ficha.office.any { f.box in it }) f.copy(office = true) else f })
        return marked.copy(guide = ficha.guideFor(marked.visible))
    }
}
