# Revisión visual de Phantom

La interfaz usa el logo original, superficies azul acero, tipografía Bricolage
Grotesque para títulos e Inter para lectura y controles. Las fuentes se incluyen
en el APK y sus licencias OFL se empaquetan en assets/licenses.

Cambios principales:

- Inicio: mapa personal/trabajo, estado de conexión y puntuación existente;
  acciones urgentes antes de la lista de configuración.
- Aplicaciones: buscador con etiqueta y botón para limpiar, pestañas por perfil,
  filas más legibles, estados vacíos útiles y diálogos con desplazamiento.
- Funciones: protección de pantalla más clara y controles de permisos agrupados.
- Ajustes: filas de navegación en vez de botones repetidos; interruptores con
  toda la fila táctil; radios con un solo objetivo accesible.
- PIN: teclado aleatorio conservado, teclas neutras grandes, botón de desbloqueo
  separado, desplazamiento para texto ampliado y áreas seguras.
- Navegación: barra Material en teléfono, rail a partir de 840dp, volver a Estado
  desde otra pestaña con Atrás; mensajes transitorios mediante Snackbar.
- Asistente de configuración: colores y logo coherentes con el nuevo tema.

## Capturas

Las imágenes en `capturas/` son renderizados de los componentes Android/Compose
reales bajo Robolectric con gráficos nativos. No son maquetas HTML ni imágenes
generadas por IA. Los nombres de apps y el estado conectado están sembrados para
revisar la interfaz; no describen un teléfono real.

- Teléfono: 390 × 844dp, densidad 3x, español.
- Texto ampliado: 360 × 800dp, densidad 3x, escala 1.3.
- Tablet: 1024 × 900dp, densidad 2x, navegación lateral.
- Se incluyen estados sin perfil conectado, PIN inicial/error y diálogos de PIN.

Para regenerarlas desde `phantom` (sin generar un APK):

```bash
./gradlew testDebugUnitTest --tests dev.phantom.app.ui.vault.VaultVisualReviewTest
```

Salida: `app/build/reports/visual-review/`. Las copias de revisión se entregan en
`docs/capturas/`. El diseño y los tokens están documentados en `DESIGN.md`.

El contraste de los textos, azul y colores de estado sobre las tres superficies
se calcula en `design/contrast.json`: todos esos pares superan 4.5:1.
El detector impeccable no reportó hallazgos; su cobertura de Kotlin es limitada.

Pendiente en dispositivo real: insets exactos de cada fabricante, teclado IME,
gestos, TalkBack, biometría, accesibilidad de pantalla y comportamiento del perfil
de trabajo. No se realizó una instalación ni un empaquetado APK durante la edición.
El script manual `scripts/build-apk.sh` conserva la versión solicitada 1.0.4.

## Resultado de esta revisión

Pasaron 152 pruebas en 19 suites, sin errores ni pruebas omitidas. Se revisaron
11 capturas nativas, incluidos dos diálogos y variantes de texto ampliado/tablet.
Resultado reproducible en `design/validation.json`. No se generó un APK.
