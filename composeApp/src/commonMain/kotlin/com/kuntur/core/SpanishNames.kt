package com.kuntur.core

/** Nombres de países en español a partir del código de 2 letras. */
object SpanishNames {
    private val names: Map<String, String> = mapOf(
        "AD" to "Andorra", "AE" to "Emiratos Árabes Unidos", "AF" to "Afganistán", "AL" to "Albania", "AM" to "Armenia",
        "AO" to "Angola", "AR" to "Argentina", "AT" to "Austria", "AU" to "Australia", "AW" to "Aruba",
        "AZ" to "Azerbaiyán", "BA" to "Bosnia y Herzegovina", "BB" to "Barbados", "BD" to "Bangladés", "BE" to "Bélgica",
        "BG" to "Bulgaria", "BH" to "Baréin", "BM" to "Bermudas", "BN" to "Brunéi", "BO" to "Bolivia", "BR" to "Brasil",
        "BS" to "Bahamas", "BW" to "Botsuana", "BY" to "Bielorrusia", "BZ" to "Belice", "CA" to "Canadá", "CH" to "Suiza",
        "CI" to "Costa de Marfil", "CL" to "Chile", "CM" to "Camerún", "CN" to "China", "CO" to "Colombia",
        "CR" to "Costa Rica", "CU" to "Cuba", "CW" to "Curazao", "CY" to "Chipre", "CZ" to "Chequia", "DE" to "Alemania",
        "DK" to "Dinamarca", "DO" to "República Dominicana", "DZ" to "Argelia", "EC" to "Ecuador", "EE" to "Estonia",
        "EG" to "Egipto", "ES" to "España", "ET" to "Etiopía", "FI" to "Finlandia", "FJ" to "Fiyi", "FO" to "Islas Feroe",
        "FR" to "Francia", "GB" to "Reino Unido", "GE" to "Georgia", "GG" to "Guernsey", "GH" to "Ghana",
        "GI" to "Gibraltar", "GL" to "Groenlandia", "GR" to "Grecia", "GT" to "Guatemala", "GU" to "Guam",
        "HK" to "Hong Kong", "HN" to "Honduras", "HR" to "Croacia", "HU" to "Hungría", "ID" to "Indonesia",
        "IE" to "Irlanda", "IL" to "Israel", "IM" to "Isla de Man", "IN" to "India", "IQ" to "Irak", "IR" to "Irán",
        "IS" to "Islandia", "IT" to "Italia", "JE" to "Jersey", "JM" to "Jamaica", "JO" to "Jordania", "JP" to "Japón",
        "KE" to "Kenia", "KG" to "Kirguistán", "KH" to "Camboya", "KR" to "Corea del Sur", "KW" to "Kuwait",
        "KY" to "Islas Caimán", "KZ" to "Kazajistán", "LA" to "Laos", "LB" to "Líbano", "LI" to "Liechtenstein",
        "LK" to "Sri Lanka", "LT" to "Lituania", "LU" to "Luxemburgo", "LV" to "Letonia", "LY" to "Libia",
        "MA" to "Marruecos", "MC" to "Mónaco", "MD" to "Moldavia", "ME" to "Montenegro", "MK" to "Macedonia del Norte",
        "MM" to "Myanmar", "MN" to "Mongolia", "MO" to "Macao", "MT" to "Malta", "MU" to "Mauricio", "MV" to "Maldivas",
        "MX" to "México", "MY" to "Malasia", "MZ" to "Mozambique", "NA" to "Namibia", "NC" to "Nueva Caledonia",
        "NG" to "Nigeria", "NL" to "Países Bajos", "NO" to "Noruega", "NP" to "Nepal", "NZ" to "Nueva Zelanda",
        "OM" to "Omán", "PA" to "Panamá", "PE" to "Perú", "PF" to "Polinesia Francesa", "PH" to "Filipinas",
        "PK" to "Pakistán", "PL" to "Polonia", "PR" to "Puerto Rico", "PS" to "Palestina", "PT" to "Portugal",
        "PY" to "Paraguay", "QA" to "Catar", "RE" to "Reunión", "RO" to "Rumania", "RS" to "Serbia", "RU" to "Rusia",
        "SA" to "Arabia Saudita", "SD" to "Sudán", "SE" to "Suecia", "SG" to "Singapur", "SI" to "Eslovenia",
        "SK" to "Eslovaquia", "SN" to "Senegal", "SV" to "El Salvador", "SY" to "Siria", "TH" to "Tailandia",
        "TJ" to "Tayikistán", "TM" to "Turkmenistán", "TN" to "Túnez", "TR" to "Turquía", "TT" to "Trinidad y Tobago",
        "TW" to "Taiwán", "TZ" to "Tanzania", "UA" to "Ucrania", "UG" to "Uganda", "US" to "Estados Unidos",
        "UY" to "Uruguay", "UZ" to "Uzbekistán", "VE" to "Venezuela", "VN" to "Vietnam", "XK" to "Kosovo",
        "YE" to "Yemen", "ZA" to "Sudáfrica", "ZM" to "Zambia", "ZW" to "Zimbabue",
    )

    fun of(code: String): String? = names[code.uppercase()]
}
