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
    /** Documentación que hay que aportar. Vacía si no se ha revisado: entonces la dice la IA. */
    val papers: List<Paper> = emptyList(),
    /** Preguntas que solo sirven para saber qué documentación aportar. */
    val paperQuestions: List<Question> = emptyList(),
    /** De dónde sale [papers] y otros avisos. */
    val tips: List<String> = emptyList(),
) {
    /** Un documento que se aporta siempre, o solo si se cumple [anyOf] y, si lo hay, [andAnyOf]. */
    data class Paper(
        val name: String, val why: String = "",
        val anyOf: List<String> = emptyList(), val andAnyOf: List<String> = emptyList(),
        val mandatory: Boolean = true,
    )

    /** Qué hay que aportar, con lo que ya se supiera del documento ([known]). */
    fun profileFor(known: DocProfile?): DocProfile {
        val p = known ?: DocProfile()
        return p.copy(
            title = p.title.ifBlank { name },
            requiredDocs = papers.map { RequiredDoc(it.name, it.why, it.mandatory) },
            tips = (tips + p.tips).distinct(),
        )
    }

    fun docRules() = DocRules(
        questions, papers.filter { it.anyOf.isNotEmpty() }.map { DocRule(it.name, it.anyOf, it.andAnyOf) }, paperQuestions,
    )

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

    private const val LEGAL = "Representante legal, en su caso"
    private const val LEGAL_MINOR = "Representante legal (menor/tutelado…), en su caso"
    private const val NOTICES = "se indiquen en el apartado “domicilio a efectos de notificaciones” o, en su defecto, al solicitante"
    private const val WHO_ACTS = "¿Interviene un representante legal?"
    private const val OTHER_NAMES = "¿Cuántos nombres más has usado, además del actual?"
    private const val MINORS = "¿Cuántos hijos menores de edad tienes?"
    private const val HAS_MINORS = "En el caso de que tuviese hijos menores de edad"
    private const val SURNAMES = "¿Con qué apellidos se inscribirá?"

    private const val HIRES = "¿Quién contrata?"
    private const val WORK_NOW = "Si es una renovación, ¿cuál es tu situación laboral?"
    private const val BUSINESS_NOW = "Si es una renovación, ¿cómo está tu actividad?"
    private const val MOTHER_TONGUE = "¿Tu lengua materna es el español?"
    private const val NOT_RENEWAL = "No es una renovación"

    /** Identificador de una pregunta que solo cambia la documentación. */
    private fun doc(id: String) = DocRules.EXTRA_ID + id

    private val schoolAge = Question(doc("escolar"), "¿Tienes a tu cargo menores en edad de escolarización obligatoria?")
    private val passport = Ficha.Paper("Pasaporte completo en vigor (copia de todas las hojas)", "O título de viaje, o cédula de inscripción.")
    private const val FOREIGN = "Los documentos extranjeros van traducidos por traductor jurado y legalizados o apostillados, salvo que estén exentos."
    private fun official(sheets: String) =
        "Lista tomada de $sheets del Ministerio de Inclusión, consultadas el 22-12-2026, para los casos más habituales. Compruébala antes de presentar."

    private val legal = Question("legal", "¿Actúa por la persona extranjera un representante legal (padre, madre, tutor…)?")
    private val notices = Question("notificaciones", "¿Quieres las notificaciones en un domicilio distinto del de quien la pide?")
    /** Nacionalidad, hoja 4: la documentación de cada caso, en dos columnas. */
    private fun documents(top: Float, bottom: Float, case: String, quote: String, right: Boolean) = Ficha.Section(
        copies(3, 8, if (right) Ficha.Band(3, top, bottom, left = 290f) else Ficha.Band(3, top, bottom, right = 290f)), listOf(case), quote,
    )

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
                legal,
                representative,
                notices,
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 310f, 325f), listOf(legal.id), LEGAL),
                Ficha.Section(Ficha.Band(0, 389f, 406f, right = 450f), listOf("sociedad"), "Rellenar en caso de constituirse en persona jurídica"),
                Ficha.Section(Ficha.Band(0, 523f, 608f), listOf(representative.id), REPRESENTATIVE),
                Ficha.Section(Ficha.Band(0, 654f, 722f), listOf(notices.id), NOTICES),
                Ficha.Section(Ficha.Band(1, 124f, 162f), listOf("inicial"), "Supuesto general de residente fuera de España (art. 85)"),
                Ficha.Section(Ficha.Band(1, 207f, 245f), listOf("renovacion"), "Titular de autorización de residencia temporal y trabajo cuenta propia Inicial/Renovada"),
                Ficha.Section(Ficha.Band(1, 289f, 299f), listOf("ampliacion"), "Misma actividad en varias Comunidades Autónomas"),
            ),
            quotesInText = true,
            paperQuestions = listOf(
                Question(doc("sigue"), "Sigo con la misma actividad", BUSINESS_NOW),
                Question(doc("cese"), "Tengo concedida la protección por cese de actividad", BUSINESS_NOW),
                Question(doc("fin"), "Se interrumpió por causas ajenas a mí", BUSINESS_NOW),
                Question(doc("familiar"), "Un familiar tiene medios para mantenerme", BUSINESS_NOW),
                Question(doc("inicial"), NOT_RENEWAL, BUSINESS_NOW),
                schoolAge,
            ),
            papers = listOf(
                passport,
                Ficha.Paper("Certificado de antecedentes penales", "De los países donde has vivido los cinco años antes de entrar en España.", listOf("inicial")),
                Ficha.Paper(
                    "Licencias o permisos para abrir el negocio, y cómo está cada uno",
                    "En comercios y servicios de hasta 750 m², la declaración responsable o la comunicación previa.", listOf("inicial"),
                ),
                Ficha.Paper("Título o acreditación profesional", "Con la homologación o la colegiación, si se exigen.", listOf("inicial")),
                Ficha.Paper("Prueba de la inversión prevista y del empleo que crea", "Vale el informe de valoración de ATA, UPTA, CIAE, OPA o UATAE.", listOf("inicial")),
                Ficha.Paper("Concesión de la protección por cese de actividad", "", listOf("renovacion"), listOf(doc("cese"))),
                Ficha.Paper("Acreditación de la causa ajena a ti", "", listOf("renovacion"), listOf(doc("fin"))),
                Ficha.Paper("Acreditación del parentesco y de los medios económicos del familiar", "", listOf("renovacion"), listOf(doc("familiar"))),
                Ficha.Paper("Informe de escolarización de los menores", "", listOf("renovacion"), listOf(schoolAge.id)),
            ),
            tips = listOf(official("las hojas informativas 14 y 15"), FOREIGN, "Para ampliar a otras comunidades autónomas no hay lista: pregunta en la Oficina de Extranjería."),
        ),
        Ficha(
            hash = "68c03d971fb7d312e32fce4f6285d0a6e07be91ced0e6617465907243280e309",
            name = "EX-03, residencia y trabajo por cuenta ajena",
            questions = listOf(
                Question("inicial", "Autorización inicial", T),
                Question("renovacion", "Renovación", T),
                legal,
                Question("empresa", "¿La empresa actúa por medio de un representante legal?"),
                representative,
                notices,
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 305f, 320f), listOf(legal.id), LEGAL_MINOR),
                Ficha.Section(Ficha.Band(0, 471f, 488f), listOf("empresa"), LEGAL),
                Ficha.Section(Ficha.Band(0, 532f, 661f), listOf("inicial"), "DATOS DEL CONTRATO DE TRABAJO EN AUTORIZACIÓN INICIAL"),
                Ficha.Section(Ficha.Band(0, 709f, 805f), listOf(representative.id), REPRESENTATIVE),
                Ficha.Section(Ficha.Band(1, 96f, 166f), listOf(notices.id), NOTICES),
                Ficha.Section(
                    listOf(Ficha.Band(1, 236f, 274f, left = 500f), Ficha.Band(1, 294f, 493f)),
                    listOf("inicial"), "CONTRATO INFERIOR A UN AÑO",
                ),
                Ficha.Section(Ficha.Band(1, 524f, 603f), listOf("renovacion"), "Titular de autorización de residencia temporal y trabajo cuenta ajena inicial/renovada"),
            ),
            quotesInText = true,
            paperQuestions = listOf(
                Question(doc("sociedad"), "Una sociedad (S.L., S.A., cooperativa…)", HIRES),
                Question(doc("autonomo"), "Una persona autónoma", HIRES),
                Question(doc("hogar"), "Una familia, para empleo de hogar", HIRES),
                Question(doc("nadie"), "Es una renovación", HIRES),
                Question(doc("igual"), "Sigo en el mismo trabajo", WORK_NOW),
                Question(doc("nuevo"), "Tengo un contrato nuevo o con otra empresa", WORK_NOW),
                Question(doc("fin"), "Se acabó mi contrato por causas ajenas a mí", WORK_NOW),
                Question(doc("prestacion"), "Cobro una prestación por desempleo o de inserción", WORK_NOW),
                Question(doc("violencia"), "Dejé el trabajo por violencia de género o sexual", WORK_NOW),
                Question(doc("inicial"), NOT_RENEWAL, WORK_NOW),
                schoolAge,
            ),
            papers = listOf(
                passport,
                Ficha.Paper("Contrato de trabajo firmado, en modelo oficial", anyOf = listOf("inicial")),
                Ficha.Paper("Título o acreditación profesional", "Si la profesión lo exige.", listOf("inicial"), mandatory = false),
                Ficha.Paper("Acreditación de que no se aplica la situación nacional de empleo", "Si marcas uno de los supuestos de exención.", listOf("inicial"), mandatory = false),
                Ficha.Paper("Identificación fiscal de quien contrata", "O su consentimiento para comprobarla.", listOf("inicial")),
                Ficha.Paper(
                    "Escritura de constitución inscrita y poder de quien firma por la empresa", "",
                    listOf("inicial"), listOf(doc("sociedad")),
                ),
                Ficha.Paper(
                    "Solvencia de la empresa en los últimos tres años", "IRPF, IVA, Impuesto sobre Sociedades o informe de vida laboral de la empresa.",
                    listOf("inicial"), listOf(doc("sociedad"), doc("autonomo")),
                ),
                Ficha.Paper("Memoria descriptiva del puesto", "", listOf("inicial"), listOf(doc("sociedad"), doc("autonomo"))),
                Ficha.Paper("Última declaración de la renta o certificado de ingresos de quien emplea", "", listOf("inicial"), listOf(doc("hogar"))),
                Ficha.Paper("Contrato de trabajo nuevo", "", listOf("renovacion"), listOf(doc("nuevo"))),
                Ficha.Paper("Acreditación de que el contrato terminó por causas ajenas a ti", "", listOf("renovacion"), listOf(doc("fin"))),
                Ficha.Paper("Inscripción como demandante de empleo o prueba de que buscas trabajo", "", listOf("renovacion"), listOf(doc("fin"))),
                Ficha.Paper("Resolución que concede la prestación", "", listOf("renovacion"), listOf(doc("prestacion"))),
                Ficha.Paper(
                    "Acreditación de la violencia y de que el contrato terminó por ese motivo", "Por ejemplo, orden de protección o informe del Ministerio Fiscal.",
                    listOf("renovacion"), listOf(doc("violencia")),
                ),
                Ficha.Paper("Informe de escolarización de los menores", "", listOf("renovacion"), listOf(schoolAge.id)),
            ),
            tips = listOf(official("las hojas informativas 12 y 13"), FOREIGN),
        ),
        Ficha(
            hash = "4f5fce6795ef212876219ba7c20bab03aa10c7c5ec89abc8fb52b360fa4426b8",
            name = "EX-11, residencia de larga duración",
            questions = listOf(
                Question("larga", "Residencia de larga duración", T),
                Question("largaUE", "Residencia de larga duración-UE", T),
                legal,
                representative,
                notices,
            ),
            rules = listOf(
                Ficha.Section(Ficha.Band(0, 332f, 350f), listOf(legal.id), "(menor/tutelado…), en su caso"),
                Ficha.Section(Ficha.Band(0, 440f, 526f), listOf(representative.id), REPRESENTATIVE),
                Ficha.Section(Ficha.Band(0, 586f, 658f), listOf(notices.id), NOTICES),
                Ficha.Section(Ficha.Band(1, 117f, 262f), listOf("larga"), "Supuesto general 5 años de residencia continuada en España (art. 183.1)"),
                Ficha.Section(Ficha.Band(1, 307f, 380f), listOf("largaUE"), "con recursos económicos y seguro de enfermedad (art. 176.1.a)"),
            ),
            quotesInText = true,
            paperQuestions = listOf(
                Question(doc("especial"), "¿Pides la larga duración por un supuesto distinto del general de cinco años?"),
                schoolAge,
            ),
            papers = listOf(
                passport,
                Ficha.Paper("Justificante del pago de la tasa"),
                Ficha.Paper("Certificado de antecedentes penales", "Del país de origen o de donde has vivido los últimos cinco años, si procede.", mandatory = false),
                Ficha.Paper("Acreditación del supuesto que marcas", "Pensión, nacimiento en España, tutela, refugio…", listOf("larga"), listOf(doc("especial"))),
                Ficha.Paper("Informe de escolarización de los menores", "", listOf("larga"), listOf(schoolAge.id)),
                Ficha.Paper("Acreditación de ingresos fijos y regulares suficientes", "Para ti y, si la tienes, tu familia.", listOf("largaUE")),
                Ficha.Paper("Seguro de enfermedad", "", listOf("largaUE")),
                Ficha.Paper(
                    "Acreditación de periodos anteriores de residencia", "Si cuentas tiempo con tarjeta azul-UE, estudios, investigación o protección internacional.",
                    listOf("largaUE"), mandatory = false,
                ),
            ),
            tips = listOf(official("las hojas informativas 49 y 50"), FOREIGN),
        ),
        // El ejemplar para la Administración (hojas 1 a 5) y, después, el del interesado.
        Ficha(
            hash = "6433e1c058f5aceccf174dbffa419f98da63610d32291351cf499792f91b2f7f",
            name = "Nacionalidad española por residencia",
            questions = listOf(
                Question("general", "Caso general", T),
                Question("reducido", "Dos años: país iberoamericano, Andorra, Filipinas, Guinea Ecuatorial o Portugal", T),
                Question("sefardi", "Dos años: origen sefardí", T),
                Question("nacido", "Nacido en España", T),
                Question("optar", "No ejercí a tiempo el derecho a optar", T),
                Question("tutela", "He estado en tutela, guarda o acogimiento", T),
                Question("casadoEsp", "Casado/a con español/a", T),
                Question("viudoEsp", "Viudo/a de español/a", T),
                Question("descendiente", "Descendiente de español", T),
                Question("refugiado", "Refugiado o apátrida", T),
                Question("nombres0", "Ninguno", OTHER_NAMES),
                Question("nombres1", "Uno", OTHER_NAMES),
                Question("nombres2", "Dos", OTHER_NAMES),
                Question("casado", "¿Estás casado/a?"),
            ) + CHILDREN.map { Question("menores${it.first}", it.second, MINORS) } + listOf(
                Question("militar", "¿Formas parte del personal de las Fuerzas Armadas?"),
                Question("legal0", "No, la pide una persona adulta por sí misma", WHO_ACTS),
                Question("legal14", "Sí: menor de 14 años o capacidad modificada judicialmente", WHO_ACTS),
                Question("legal18", "Sí, asistiendo a la persona: de 14 a 17 años, o puede actuar por sí misma", WHO_ACTS),
                Question("dos", "¿Son dos los representantes legales?"),
                Question("poder", "¿Presenta la solicitud alguien con un mandato o poder tuyo?"),
                Question("papel", "¿Quieres las notificaciones en papel, y no electrónicas?"),
                Question("apellidos2", "Tengo dos apellidos", SURNAMES),
                Question("apellidos1", "Tengo uno y puedo acreditar el de mi madre", SURNAMES),
                Question("apellidosDup", "Tengo uno y no conozco el de mi madre", SURNAMES),
                Question("apellidosUso", "No puedo acreditar quiénes son mis padres", SURNAMES),
                Question("otrosDocs", "¿Vas a añadir otros documentos que no estén en la lista?"),
            ),
            rules = listOf(
                Ficha.Section(copies(0, 5, Ficha.Band(0, 285f, 307f)), listOf("nombres1", "nombres2"), "En caso afirmativo, indíquelos"),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 313f, 334f)), listOf("nombres2"), "En caso afirmativo, indíquelos"),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 434f, 480f)), listOf("casado"), "En el caso de estar casado/a, indique los datos del cónyuge"),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 514f, 531f)), listOf("menores1", "menores2", "menores3", "menores4"), HAS_MINORS),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 531f, 549f)), listOf("menores2", "menores3", "menores4"), HAS_MINORS),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 549f, 567f)), listOf("menores3", "menores4"), HAS_MINORS),
                Ficha.Section(copies(0, 5, Ficha.Band(0, 567f, 636f)), listOf("menores4"), HAS_MINORS),
                Ficha.Section(
                    copies(0, 5, Ficha.Band(0, 730f, 751f)), listOf("militar"),
                    "Si el interesado forma parte del personal al servicio de las Fuerzas Armadas",
                ),
                Ficha.Section(
                    copies(1, 6, Ficha.Band(1, 270f, 377f)) + copies(1, 6, Ficha.Band(1, 527f, 575f)),
                    listOf("legal14", "legal18"), "Representante legal (si procede)",
                ),
                Ficha.Section(
                    copies(1, 6, Ficha.Band(1, 400f, 510f)), listOf("dos"),
                    "firmada por ambos representantes legales o por el representante legal, según proceda",
                ),
                Ficha.Section(
                    copies(1, 6, Ficha.Band(1, 636f, 747f)) + copies(3, 8, Ficha.Band(3, 231f, 244f, right = 290f)),
                    listOf("poder"), "Representante voluntario (si procede)",
                ),
                // Localidad, provincia, código postal, correo y teléfonos son los mismos campos que en la hoja 2.
                Ficha.Section(copies(2, 7, Ficha.Band(2, 354f, 376f)), listOf("papel"), "No consiento en recibir notificaciones electrónicas"),
                documents(185f, 235f, "casadoEsp", "Certificado de convivencia o empadronamiento conjunto con el", right = true),
                documents(264f, 324f, "viudoEsp", "Documentación adicional para personas viudas de español/a", right = true),
                documents(350f, 365f, "refugiado", "Documentación adicional para personas con estatus de refugiado o asilo", right = true),
                documents(391f, 422f, "optar", "Documentación adicional para personas que no hayan ejercido", right = true),
                documents(449f, 483f, "descendiente", "Documentación adicional para personas descendientes de español", right = true),
                documents(513f, 528f, "sefardi", "Documentación adicional para personas con la condición de sefardíes", right = true),
                documents(396f, 432f, "legal14", "Documentación adicional para personas menores de catorce años", right = false),
                documents(476f, 515f, "legal18", "Documentación adicional para mayores de 14 años, pero menores de", right = false),
                documents(583f, 597f, "tutela", "Documentación adicional para personas que hayan estado en régimen", right = false),
                Ficha.Section(copies(4, 9, Ficha.Band(4, 263f, 303f)), listOf("apellidos2"), "El interesado/a tiene dos apellidos y"),
                Ficha.Section(copies(4, 9, Ficha.Band(4, 330f, 369f)), listOf("apellidos1"), "El interesado/a tiene un solo apellido, acredita el apellido personal de su madre"),
                Ficha.Section(copies(4, 9, Ficha.Band(4, 392f, 408f)), listOf("apellidosDup"), "El interesado/a tiene un solo apellido, y desconoce el apellido personal de su madre"),
                Ficha.Section(copies(4, 9, Ficha.Band(4, 447f, 461f)), listOf("apellidosUso"), "El interesado/a no puede acreditar la identidad de sus progenitores"),
                Ficha.Section(copies(4, 9, Ficha.Band(4, 648f, 676f)), listOf("otrosDocs"), "", stated = false),
            ),
            quotesInText = true,
            paperQuestions = listOf(
                Question(doc("mayor"), "¿Quien pide la nacionalidad es mayor de edad?"),
                Question(doc("espanol"), "Sí", MOTHER_TONGUE),
                Question(doc("otra"), "No", MOTHER_TONGUE),
            ),
            papers = listOf(
                Ficha.Paper("Certificado de nacimiento del país de origen"),
                Ficha.Paper("Pasaporte completo en vigor, y el anterior según el plazo de residencia", "Sin el anterior, vida laboral u otro documento que acredite la residencia."),
                Ficha.Paper("Certificado de antecedentes penales del país de origen", "", listOf(doc("mayor"))),
                Ficha.Paper("Certificado CCSE", "", listOf(doc("mayor"))),
                Ficha.Paper("Certificado DELE", "", listOf(doc("mayor")), listOf(doc("otra"))),
                Ficha.Paper("Mandato o poder del representante", "", listOf("poder")),
                Ficha.Paper("Documento que acredite la representación legal", "", listOf("legal14", "legal18")),
                Ficha.Paper("Certificado del centro de formación, residencia o acogida", "Que acredite el grado de integración.", listOf("legal14", "legal18")),
                Ficha.Paper("Certificación literal de nacimiento del cónyuge español", "", listOf("casadoEsp", "viudoEsp")),
                Ficha.Paper("Certificación literal de matrimonio del Registro Civil español", "", listOf("casadoEsp", "viudoEsp")),
                Ficha.Paper("Certificado de convivencia o empadronamiento conjunto con el cónyuge", "", listOf("casadoEsp")),
                Ficha.Paper("Certificación de defunción del cónyuge", "", listOf("viudoEsp")),
                Ficha.Paper("Empadronamiento conjunto o convivencia en la fecha del fallecimiento del cónyuge", "", listOf("viudoEsp")),
                Ficha.Paper("Certificado de la Oficina de Asilo y Refugio", "", listOf("refugiado")),
                Ficha.Paper("Certificado de nacimiento del padre o madre español", "", listOf("optar")),
                Ficha.Paper("Tu certificado de nacimiento del Registro Civil español, o la resolución de adopción o filiación", "", listOf("optar")),
                Ficha.Paper("Certificado de nacimiento del padre o madre inscrito en el Registro Civil español", "", listOf("descendiente")),
                Ficha.Paper("Certificado literal de nacimiento del abuelo o abuela española", "", listOf("descendiente")),
                Ficha.Paper("Acreditación de la condición de sefardí", "", listOf("sefardi")),
                Ficha.Paper("Auto del Tribunal que designa a quien ejerce la tutela, guarda o acogimiento", "", listOf("tutela")),
            ),
            tips = listOf("Lista tomada del apartado 7 del propio impreso."),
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
        val guided = marked.copy(guide = ficha.guideFor(marked.visible))
        return if (ficha.papers.isEmpty()) guided else guided.copy(profile = ficha.profileFor(schema.profile), docRules = ficha.docRules())
    }
}
