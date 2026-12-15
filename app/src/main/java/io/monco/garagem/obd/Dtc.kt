package io.monco.garagem.obd

/**
 * Descrições em português dos códigos de avaria mais comuns (OBD-II genérico),
 * com atenção aos que interessam ao 1.3 TCe (turbo, corrente, filtro de partículas).
 * Os códigos que não estão na lista recebem uma descrição pela família.
 */
object Dtc {
    private val known = mapOf(
        "P0011" to "Árvore de cames de admissão fora de ponto (verificar corrente/variador)",
        "P0014" to "Árvore de cames de escape fora de ponto (verificar corrente/variador)",
        "P0016" to "Cambota e árvore de cames dessincronizadas (corrente esticada?)",
        "P0017" to "Cambota e árvore de cames dessincronizadas (corrente esticada?)",
        "P0101" to "Sensor de caudal/pressão de ar com leitura fora do normal",
        "P0106" to "Sensor de pressão do coletor (MAP) fora do normal",
        "P0128" to "Motor demora a aquecer (termóstato aberto?)",
        "P0171" to "Mistura pobre (entrada de ar ou falta de combustível)",
        "P0172" to "Mistura rica (injetor a pingar ou sensor)",
        "P0234" to "Sobrepressão do turbo",
        "P0299" to "Turbo sem pressão suficiente (fuga ou válvula)",
        "P0300" to "Falhas de ignição aleatórias",
        "P0301" to "Falha de ignição no cilindro 1 (vela ou bobina)",
        "P0302" to "Falha de ignição no cilindro 2 (vela ou bobina)",
        "P0303" to "Falha de ignição no cilindro 3 (vela ou bobina)",
        "P0304" to "Falha de ignição no cilindro 4 (vela ou bobina)",
        "P0420" to "Eficiência do catalisador abaixo do limite",
        "P0441" to "Sistema de vapores de combustível (EVAP) com fluxo incorreto",
        "P0442" to "Pequena fuga nos vapores de combustível (tampão do depósito?)",
        "P0455" to "Fuga grande nos vapores de combustível (tampão do depósito?)",
        "P0456" to "Fuga muito pequena nos vapores de combustível",
        "P0500" to "Sensor de velocidade do veículo",
        "P0562" to "Tensão do sistema baixa (bateria ou alternador)",
        "P0563" to "Tensão do sistema alta",
        "P0606" to "Problema interno na centralina do motor",
        "P2002" to "Filtro de partículas com eficiência abaixo do limite",
        "P2463" to "Filtro de partículas com acumulação de fuligem",
        "P244A" to "Pressão diferencial do filtro de partículas demasiado baixa",
        "P244B" to "Pressão diferencial do filtro de partículas demasiado alta",
        "P2452" to "Sensor de pressão do filtro de partículas",
        "P2135" to "Sensores do pedal/borboleta em desacordo",
        "U0100" to "Perda de comunicação com a centralina do motor",
        "U0121" to "Perda de comunicação com o módulo do ABS",
    )

    fun describe(code: String): String {
        known[code]?.let { return it }
        if (code.length < 3) return "Código de avaria"
        return when (code[0]) {
            'P' -> when (code.substring(1, 3)) {
                "00", "01", "02" -> "Combustível, ar ou injeção"
                "03" -> "Ignição ou falhas de ignição"
                "04" -> "Controlo de emissões"
                "05" -> "Velocidade, ralenti ou entradas auxiliares"
                "06" -> "Centralina ou circuitos de saída"
                "07", "08", "09" -> "Caixa de velocidades"
                else -> "Motor (código específico do fabricante)"
            }
            'C' -> "Chassis (travões, direção, suspensão)"
            'B' -> "Carroçaria (airbags, conforto, iluminação)"
            'U' -> "Comunicação entre módulos"
            else -> "Código de avaria"
        }
    }
}
