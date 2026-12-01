# Kuntur

**Kuntur** (cóndor en quechua): la VPN que cruza fronteras. Países con varios servidores cada uno,
protección avanzada, aprendizaje local y **compartir la VPN con otros dispositivos**.
Un solo código (Kotlin Multiplatform + Compose) para **Android / Android TV** y **Windows**.

Versión 0.9.0 · Sin probar en dispositivos reales (ver "Qué falta verificar").

## Cómo se usa (interfaz simplificada)

Cuatro pestañas, con lo técnico escondido bajo "Avanzado":

| Pestaña | Para qué |
|---|---|
| **Inicio** | Un botón grande. Dice si estás conectado y por qué país. Si hay VPN, un acceso a Compartir |
| **Países** | Lista con la calidad en palabras (Excelente / Buena / Regular). Entras a un país y pulsas **Conectar** |
| **Compartir** | Tres pasos (VPN, zona Wi-Fi, empezar). Al compartir muestra dirección y puerto, con instrucciones para Android, iPhone, Windows y TV |
| **Ajustes** | Interruptores simples. «Protección avanzada» y «Seguridad y diagnóstico» quedan a un toque |

## Arrancar un onn / TV Box que pide IP de EE. UU.

Los onn de Walmart revisan la IP **solo en la instalación inicial** (después ya no hace falta VPN) y ya bloquean algunas VPN
conocidas. Como no admiten proxy y Android no reparte la VPN por la Wi-Fi del teléfono sin root (VPN Hotspot, la app que lo
logra, exige root y falla en Android 14), la solución pasa por un PC o un router. En **Compartir → ¿Arrancar un onn o TV Box?**:

1. **PC con Windows (recomendada, gratis)** — lo mismo que hace «Secure Hotspot» de Windscribe: Kuntur conecta a EE. UU. y
   Windows reparte esa conexión por Wi-Fi («Zona Wi-Fi móvil») o por cable (Compartir conexión). El **Modo TV Box** hace que
   Kuntur use el controlador TAP, que es el que Windows deja elegir para compartir. Incluye comprobar si el Wi-Fi del PC admite
   «red hospedada», abrir los ajustes de Windows y comprobar la IP pública.
2. **Router con cliente OpenVPN** (GL.iNet, OpenWrt): Kuntur guarda en Descargas los 3 mejores perfiles `.ovpn` del país.

Windscribe avisa de que su función depende del Wi-Fi del PC y de Windows («experimental»); lo mismo aplica aquí.

## Cómo funciona la conexión

| Plataforma | Motor | Qué hace Kuntur por ti |
|---|---|---|
| Android | Controla **«OpenVPN para Android»** por su API oficial (el túnel lo crea esa app) | Detecta si falta y te lleva a instalarla. Recuerda su firma y se niega a conectar si cambia |
| Windows | OpenVPN oficial. **Viene incluido** en el instalador de Kuntur (firmado por OpenVPN) y se instala desde dentro la primera vez | Pide el permiso de administrador estándar de Windows. Si falla, guarda un registro técnico en Seguridad |

Android todavía necesita esa segunda app; incrustar el motor dentro de Kuntur exige publicar el código de Kuntur
bajo GPL v2 (ver "Licencia").

## En Android

- Notificación permanente mientras la VPN está activa, con botones **Desconectar** y **Compartir**.
- Botón en el panel de ajustes rápidos: desliza desde arriba → lápiz de editar → arrastra **Kuntur**.
- El botón **Atrás** vuelve a la pantalla anterior; solo en Inicio sale de la app (la VPN sigue activa).
- Los servidores se **recuerdan 7 días**: un país que apareció una vez ya no desaparece en la siguiente descarga.

## Más servidores y más países

VPN Gate entrega una lista parcial que cambia según desde dónde se le pregunte. Kuntur la amplía de tres formas:

1. **Copias comunitarias** de la lista (GitHub/jsDelivr, solo HTTPS), cada 6 horas o al pulsar Actualizar. Se marcan como
   "espejo" y pesan un poco menos en el ranking. Se pueden apagar en Protección.
2. **Descubrir al conectar:** ya conectado a un país, vuelve a pedir la lista a VPN Gate y recibe otra parte.
3. **Memoria con tope por país** (30): un país con cientos de servidores no desplaza a los demás.

Todos los perfiles, vengan de donde vengan, pasan por la misma revisión de seguridad. Los servidores son de voluntarios
desconocidos: sirven para cambiar de país, no para datos sensibles.

## Compartir internet con la VPN (lo que pediste)

Teléfono con datos móviles + zona Wi-Fi activa → Kuntur abre un **proxy HTTP/HTTPS/SOCKS5** solo en la
dirección de la zona Wi-Fi. Los dispositivos conectados lo configuran en los ajustes de su Wi-Fi y salen a
internet **por el país de la VPN**, no por la red del operador.

Reglas de seguridad (probadas con sockets reales en `proxy/src/test`):

- **Falla cerrado:** si no hay VPN activa, el proxy no abre ninguna conexión; si la VPN se corta, se detiene.
- Escucha solo en la interfaz elegida (nunca `0.0.0.0`).
- No deja llegar a loopback, redes privadas, link-local ni CGNAT.
- Límite de conexiones, tiempos de espera, puerto 25 bloqueado, usuario y contraseña opcionales.
- Los nombres se resuelven dentro de la VPN: sin fugas de DNS de los clientes.
- Aplica tu lista de anuncios a los dispositivos que comparten.
- En Android corre como servicio en primer plano para que no lo cierre el sistema.

**Límite técnico:** Android no pasa el tráfico del hotspot por la VPN por sí solo (solo con root). El proxy
es la alternativa sin root, pero **no cubre UDP** (llamadas, juegos, algunas apps de video) y cada dispositivo
debe configurar el proxy a mano.

## Estado

| Parte | Estado |
|---|---|
| Servidores de VPN Gate (oficial + copias comunitarias + descubrimiento al conectar), nombres en español, ranking y aprendizaje local | Hecho, sin probar |
| Revisión de seguridad de cada perfil OpenVPN (lista blanca) | Hecho |
| Motor Android (API de OpenVPN para Android) + firma de esa app recordada | Escrito, sin probar |
| Motor Windows (OpenVPN + gestión) + comprobación de firma digital antes de ejecutarlo | Escrito, sin probar |
| DNS de seguridad dentro del túnel (AdGuard, Cloudflare, Quad9) | Hecho, sin probar |
| **Verificación de salida:** compara tu IP antes y después; si no cambia, avisa y no comparte | Hecho, sin probar |
| Proxy para compartir (HTTP/CONNECT/SOCKS5), dispositivos conectados | Hecho y **probado** en Linux |
| Reconexión automática que **retoma** el compartir | Hecho, sin probar |
| Apagado automático del compartir (30 min / 1 h / 2 h) | Hecho |
| Bloqueo de dominios sospechosos al compartir + botón **Permitir** que lo recuerda | Hecho |
| Acceso directo a los ajustes de zona Wi-Fi y detección automática | Hecho |
| Servicio en primer plano en Android | Escrito, sin probar |
| Resumen semanal, favoritos, probador de dominios | Hecho |
| VPN por app | No hecho en Kuntur: se configura dentro de «OpenVPN para Android» |
| Reglas por Wi-Fi | No hecho (Android exige permiso de ubicación para leer el nombre de la red) |
| Kill switch total | Android: ajustes del sistema (botón en Seguridad). Windows: solo DNS (`block-outside-dns`) |
| Prueba de fuga de DNS consulta por consulta | No hecho (hoy se verifica la IP) |

## Licencia

OpenVPN es GPL v2. En Windows se incluye su instalador oficial como programa aparte (sin modificar). Código fuente de
OpenVPN: https://openvpn.net/community-downloads/. En Android no se incluye código de OpenVPN.

## Si Windows avisa de "aplicación no reconocida"

Los programas sin firma digital de editor (certificado de pago) muestran el aviso de SmartScreen. Pulsa **Más información →
Ejecutar de todos modos**. Cada compilación trae `SHA256SUMS.txt` para comprobar que el archivo no fue alterado.

## Qué falta verificar (honestamente)

1. **Nada se compiló ni se ejecutó en un dispositivo.** Solo el proxy (Java) se probó aquí.
2. El motor de Android usa los números de transacción de `IOpenVPNAPIService.aidl` (rama master de ics-openvpn:
   `startVPN=4, prepare=5, prepareVPNService=6, disconnect=7, registerStatusCallback=10`). Si tu versión de
   «OpenVPN para Android» es muy antigua o cambia el orden, la conexión fallará con un mensaje.
3. Que el hotspot de tu teléfono entregue las respuestas del proxy con la VPN activa depende del fabricante.
   Es el método usado por otras apps proxy, pero hay que probarlo.
4. Windows: el aviso de administrador aparece en cada conexión.

## Cómo compilar

1. Sube la carpeta a GitHub (rama `main`). En **Actions** corre **Build** solo.
2. Descarga en **Releases → latest**: `Kuntur.apk`, `Kuntur-Setup.exe`, `Kuntur-Setup.msi`, `Kuntur-Windows-portable.zip`.
3. Si algo no compila, pega el log del job.

## Límites que conviene saber

- VPN Gate **no es privado**: algunos operadores guardan registros. La app muestra la política de cada servidor.
- No es un antivirus: bloquea dominios y avisa de riesgos, pero no escanea archivos.
