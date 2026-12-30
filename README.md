<div align="center">

# 📝 Notas

**Tus notas manuscritas de la tablet, en vivo en cualquier pantalla y conectadas con Claude.**

Una app hecha con [Claude](https://claude.com/claude-code) para estudiar mi carrera.

![Node.js](https://img.shields.io/badge/Node.js-22-339933?logo=nodedotjs&logoColor=white)
![Express](https://img.shields.io/badge/Express-5-000000?logo=express&logoColor=white)
![MCP](https://img.shields.io/badge/MCP-19_herramientas-7c5cd6)
![Docker](https://img.shields.io/badge/Docker-listo-2496ED?logo=docker&logoColor=white)
![Hecho con Claude](https://img.shields.io/badge/hecho_con-Claude-D97757?logo=claude&logoColor=white)

[Qué hace](#-qué-hace) · [Empezar](#-empezar) · [Conectar Claude](#-conectar-claude) · [Configuración](#️-configuración) · [API](#-api)

<img src="docs/visor.png" alt="Visor web con el árbol de carpetas y una nota abierta" width="850">

</div>

## ✨ Qué hace

- **Notas en vivo**: escribes en la tablet y la nota se actualiza sola en el navegador.
- **Claude lee tu letra y te contesta en la nota**: ve las páginas como imagen y puede añadir texto, fórmulas, figuras o correcciones encima.
- **Tablas interactivas**: tablas de la verdad y de planificación de procesos que se rellenan tocando, y tablas en blanco que crecen por filas y columnas.
- **Apuntes maquetados**: Claude los diseña, y llegan a la tablet como una nota sobre la que puedes escribir.
- **Matemáticas a mano**: reconoce una expresión, la resuelve y devuelve el resultado y los pasos ya dibujados.
- **Recortes de PDF**: saca una figura de una hoja de problemas y la reutiliza en cualquier nota.
- **Varios usuarios**, con carpetas, búsqueda por texto reconocido y descarga en PDF.

> Este repositorio contiene el **servidor** (visor web, API y conector MCP) y, en [`app/`](app), la **app Android** de la tablet.

## 📱 En el móvil

La web se instala como app y permite ampliar cada página con los dedos.

<div align="center">
<img src="docs/movil-lista.png" alt="Lista de notas en el móvil" height="480">
&nbsp;
<img src="docs/movil-nota.png" alt="Nota abierta en el móvil" height="480">
</div>

## 🎨 Apuntes maquetados

Seis temas y siete papeles, con rotulador, círculos a mano, cajas, post-its, fórmulas (KaTeX), diagramas (Mermaid), gráficas (Chart.js) y dibujos de trazo irregular (Rough.js).

| Pastel | Cuaderno | Pizarra |
|:---:|:---:|:---:|
| ![Tema pastel](docs/tema-pastel.png) | ![Tema cuaderno](docs/tema-cuaderno.png) | ![Tema pizarra](docs/tema-pizarra.png) |
| **Académico** | **Moderno** | **Bullet journal** |
| ![Tema académico](docs/tema-academico.png) | ![Tema moderno](docs/tema-moderno.png) | ![Tema bullet](docs/tema-bullet.png) |

Todas las piezas del kit están en la [guía de apuntes](src/guiaApuntes.md), que es también la que lee Claude.

## 🚀 Empezar

Necesitas Docker. La imagen ya incluye Chromium y las fuentes.

```bash
git clone https://github.com/DarioErades/Notas.git
cd Notas
cp .env.example .env
```

Pon un `NOTAS_TOKEN` en el `.env` y arranca:

```bash
docker build -t notas .
docker run -d --name notas --env-file .env -p 3000:3000 -v "$PWD/datos:/datos" notas
```

Abre <http://localhost:3000/notas/> y escribe el token. La lista estará vacía hasta que un cliente suba notas por la [API](#-api).

<details>
<summary><b>Con Traefik y HTTPS</b></summary>

[`docker-compose.yml`](docker-compose.yml) es el despliegue real, con Traefik en la red externa `coolify`. Cambia el dominio de las etiquetas por el tuyo y ejecuta `docker compose up -d --build`.

</details>

<details>
<summary><b>Sin Docker</b></summary>

Con Node.js 22 y Chromium instalados:

```bash
npm ci
CHROMIUM=/usr/bin/chromium node --env-file=.env src/index.js
```

Los datos se guardan en `./datos`.

</details>

## ✍️ App de la tablet

En [`app/`](app), hecha con Kotlin y Jetpack Compose. Necesitas JDK 21 y el SDK de Android (API 35), con `ANDROID_HOME` apuntando a él.

```bash
cd app
cp notas.properties.example notas.properties
./gradlew assembleDebug
```

En `notas.properties` van la dirección del servidor, el token y los usuarios con el hash de su PIN. Si no existe, la app se compila con un usuario `demo` y PIN `0000`. El APK queda en `app/app/build/outputs/apk/debug/`.

Para `assembleRelease` hace falta además tu propio `app/firma.jks`, con alias `notas`, y su contraseña en `claveFirma`.

> [!WARNING]
> El token queda dentro del APK. No publiques los que compiles con el tuyo.

## 🤖 Conectar Claude

Añade un conector personalizado en Claude con esta dirección. El servidor tiene que ser accesible por HTTPS desde internet:

```
https://tu-dominio.es/notas/mcp/<NOTAS_TOKEN>
```

> [!WARNING]
> Esa dirección lleva el token y da acceso a todas las notas. No la compartas. Si tu cliente admite cabeceras, usa `/notas/mcp` con `Authorization: Bearer <NOTAS_TOKEN>`.

| Para | Herramientas |
|---|---|
| Leer notas | `listar_notas` · `buscar_notas` · `ver_nota` · `ultima_nota` |
| Escribir en ellas | `escribir_en_nota` · `crear_tabla` · `crear_pizarra` · `crear_paginas_pizarra` |
| Maquetar apuntes | `guia_apuntes` · `previsualizar_apuntes` · `crear_apuntes` · `estado_apuntes` |
| Trabajar con PDF | `subir_pdf` · `ver_pagina_pdf` · `buscar_en_pdf` · `recortar_pdf` · `listar_recortes` |
| Google Drive | `conectar_drive` · `buscar_en_drive` |

Para recortar con precisión, Claude ve cada página del PDF con una rejilla de coordenadas:

<div align="center">
<img src="docs/rejilla.png" alt="Página de un PDF con la rejilla de coordenadas" width="420">
</div>

## ⚙️ Configuración

Todo va en el `.env`. Solo el token es obligatorio.

| Variable | Para qué sirve | Por defecto |
|---|---|---|
| `NOTAS_TOKEN` | Acceso a la web, la API y el MCP | — |
| `USUARIOS` | Usuarios separados por comas; el primero es el usuario por defecto | `dario` |
| `BASE_PATH` | Ruta bajo la que se sirve todo | `/notas` |
| `PORT` | Puerto | `3000` |
| `DATOS` | Carpeta de datos | `/datos` en Docker, `./datos` fuera |
| `GEMINI_API_KEY`, `GROQ_API_KEY`, `ANTHROPIC_API_KEY` | Motores para resolver matemáticas | — |
| `MOTOR_PREFERIDO` | `gemini`, `groq` o `claude` | El primero con clave |
| `GEMINI_MODELO`, `GROQ_MODELO`, `GROQ_MODELO_TEXTO` | Cambiar de modelo | — |
| `URL_PUBLICA` | Dirección pública, para volver desde Google | El dominio de este despliegue |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Leer PDF privados de Drive, en solo lectura | — |

## 🔌 API

Cuelga de `/notas/api` y pide `Authorization: Bearer <NOTAS_TOKEN>`. El usuario va en la cabecera `X-Usuario`.

| Método | Ruta | Qué hace |
|---|---|---|
| `GET` | `/notas` | Lista las notas |
| `PUT` | `/notas/:id` | Crea o reemplaza los datos de una nota |
| `PATCH` | `/notas/:id` | Cambia título o carpeta sin tocar las páginas |
| `DELETE` | `/notas/:id` | Borra la nota; la tablet se entera al sincronizar |
| `PUT` | `/notas/:id/paginas/:n` | Sube una página en PNG o JPEG |
| `GET` | `/notas/:id/paginas/:n.png` | Devuelve la imagen de una página |
| `GET` | `/notas/:id/pdf` | Descarga la nota en PDF |
| `GET` | `/notas/nuevas`, `/notas/adiciones`, `/notas/borradas`, `/apuntes` | Lo que la tablet tiene pendiente de aplicar |
| `POST` | `/matematicas` | Reconoce y resuelve una expresión |
| `POST` | `/pdfs?nombre=…` | Sube un PDF para recortarlo |
| `GET` · `PUT` | `/app/version`, `/app/apk` | Actualizaciones de la app de la tablet |

<details>
<summary><b>Ejemplo: subir una nota de una página</b></summary>

```bash
API=http://localhost:3000/notas/api
AUTH="Authorization: Bearer $NOTAS_TOKEN"

curl -X PUT "$API/notas/prueba" -H "$AUTH" -H "X-Usuario: ana" \
  -H "Content-Type: application/json" \
  -d '{"titulo":"Mi nota","ruta":["Física"],"modificada":1767225600000,"numPaginas":1,"paginas":[{"texto":"Hola"}]}'

curl -X PUT "$API/notas/prueba/paginas/1" -H "$AUTH" -H "X-Usuario: ana" \
  -H "Content-Type: image/png" --data-binary @pagina.png
```

</details>

## 🧱 Cómo está hecho

```
src/
├── index.js              Rutas de la web, la API y el MCP
├── almacen.js            Notas y colas de sincronización, en ficheros
├── mcp.js                Herramientas para Claude
├── apuntes.js            HTML → PDF con Chromium
├── guiaApuntes.md        Guía del kit de estilos
├── recortes.js           Figuras recortadas de PDF
├── matematicas.js        Reconocer y resolver expresiones
├── latex.js              LaTeX → PNG
├── pdf.js                Exportar una nota a PDF
├── drive.js              Lectura de Google Drive
└── appActualizacion.js   Versión y APK de la tablet
public/                   Visor web instalable y kit de apuntes
app/                      App Android de la tablet
```

No hay base de datos: cada nota es una carpeta con su `meta.json` y una imagen por página. La copia de seguridad es copiar `datos/`.

La tablet manda. Lo que se añade desde fuera queda en cola, y ella lo descarga, lo pinta y confirma.
