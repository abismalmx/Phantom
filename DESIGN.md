# Phantom — bóveda de dos perfiles

Modo Operate. Mejora visual de una aplicación Android existente.

Dirección base: `design/direction.txt`, reparto web-premium semilla 103. Se fijaron
cobalto y tinta fría por la marca azul existente; el historial se copió al proyecto
porque el archivo global es de solo lectura. No se modifica el historial global.

Tokens: fondo #0A0D12; superficie #141922; superficie elevada #19222E;
texto #F1F5F9; secundario #A3AFBF; azul #5B9DFF. Verde #34D399, ámbar #FBBF24
y rosa #FB7185 identifican estados, nunca la identidad de marca.

Tipografía: Bricolage Grotesque en títulos de pantalla, Inter en controles y
lectura. Fuentes incluidas en res/font, licencias OFL en design/fonts. No hay
fuentes remotas en ejecución. Números de puntuación: cifras tabulares de Inter.

Composición: un mapa de dos perfiles y el escudo original ocupan el inicio,
seguido por configuración pendiente, acciones urgentes y detalle de políticas.
La imagen no se repite en cada tarjeta. Las secciones usan encabezados externos
y filas agrupadas en superficies; los ajustes dejan de parecer una lista de CTAs.

```
[Phantom                         bloquear]
[Estado de tu bóveda                    ]
[         escudo original               ]
[  Personal    | separación |  Trabajo   ]
[  estado de conexión / puntuación real  ]
[Configuración pendiente                ]
[Acciones urgentes                      ]
[Detalle de protecciones                ]
[Estado | Apps | Funciones | Ajustes     ]
```

Alineación izquierda para encabezados y lectura. Solo el mapa de perfiles y el
PIN se centran. Medida máxima 760dp. En teléfono navegación Material inferior;
a partir de 840dp, rail. Este es el único reemplazo funcional del reparto top-nav:
se adapta a Material Android para cuatro destinos alcanzables con el pulgar.
Los motivos de puntos solo pertenecen al mapa de separación de perfiles, nunca
como textura detrás de texto. Las cortinas de entrada se omiten en modo Operate:
no retrasar el acceso a los controles ni añadir movimiento decorativo.
Los tamaños web se traducen a dp y los radios de panel a 16dp según Material.

Invención material: acero pavonado, superficies frías mates y líneas plateadas,
extraído del escudo del cliente. No se imita metal con brillos o gradientes.
Momento firma: el escudo en el mapa de perfiles, unido al estado real del perfil.
No hay certificación o promesa de aislamiento inventada.

Crítica previa: se descartó un dashboard de cuatro contadores porque no describe
el propósito de Phantom. El mapa y las acciones se basan en sus dos perfiles,
congelación y permisos. No se introducen gráficos de actividad ni datos ficticios.

Verificación: compilación y pruebas, contraste de tokens y capturas nativas de
pruebas cuando sea posible. Capturas de laboratorio se rotulan como tales;
no sustituyen una revisión en dispositivo real. El script APK sigue siendo manual.
