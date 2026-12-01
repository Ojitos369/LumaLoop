# Paridad del editor con Botlery

Inventario de las opciones de edición del editor estilo Galaxy de Botlery frente al editor previo de LumaLoop
(`GalaxyMediaEditor`), antes del port. "Sí" significa que LumaLoop ya la ofrecía.

## Imagen

| Opción de Botlery | LumaLoop antes |
|---|---|
| Recorte con marco fijo centrado (se mueve la imagen) | No (recorte con marco móvil) |
| Proporciones: libre, original, 1:1, 3:4, 4:3, 9:16, 16:9, wallpaper | Sí (wallpaper sin orientación por ratio) |
| Wallpaper con orientación según el ratio (horizontal/vertical) | No |
| Ángulo libre y enderezar | No |
| Perspectiva horizontal y vertical | No |
| Rotar 90° | Sí |
| Voltear | Sí (solo horizontal) |
| Filtros (película, monotono, etc.) con miniaturas | No |
| Tono: brillo, exposición, contraste, saturación, temperatura, nitidez, realces, sombras, tinte, definición, auto | No |
| Color puntual | No |
| Decoraciones: dibujo (pluma), borrador | No |
| Decoraciones: texto y stickers | No |
| Comparar con el original | No |
| Deshacer / rehacer | Sí |
| Revertir al original (respaldo) | Parcial (solo descarta cambios de la sesión) |
| Guardar sobre el original con respaldo | Parcial (sobrescribe, sin respaldo) |
| Guardar copia | Sí |
| Tamaño y formato de salida | No |

## Video

| Opción de Botlery | LumaLoop antes |
|---|---|
| Recorte de tiempo con tira de miniaturas | Sí |
| Recorte de cuadro con marco fijo centrado | No (marco móvil) |
| Proporción con orientación del video (wallpaper incluido) | Parcial |
| Ángulo, enderezar y perspectiva | No |
| Rotar 90° y voltear | Sí |
| Filtros y tono | No |
| Decoraciones | No |
| Silenciar | Sí |
| Reemplazar audio (banda sonora) | No |
| Resolución y códec de salida (H.264 / HEVC) | No |
| Exportar con Media3 Transformer | Sí |
| Guardar sobre el original con respaldo / guardar copia / revertir | Parcial (sin respaldo ni revertir) |
| Velocidad | Sí (LumaLoop) / no está en Botlery |

El editor previo se conserva para el flujo del reloj (`isWatch`), que exporta a archivo y lo entrega a `WatchRepo`.
