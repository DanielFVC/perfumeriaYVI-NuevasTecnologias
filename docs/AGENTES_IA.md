# Agentes de IA — Perfumería YVI

La aplicación tiene **dos agentes de IA clásicos** que trabajan sobre el inventario y **se comunican entre ellos por mensajes**:

| | Agente reactivo de stock | Agente deliberativo de compras |
|---|---|---|
| **Tipo** | Reactivo simple (de reflejo) | Deliberativo (basado en metas: creencias → metas → plan) |
| **Clase** | `agentes/AgenteReactivoStock.java` | `agentes/AgenteDeliberativoCompras.java` |
| **Percibe** | Cada venta registrada, corregida o anulada, y una revisión del inventario cada 10 min | El historial de ventas por mes, el stock, el precio de compra y las solicitudes del agente reactivo |
| **Decide** | Con reglas fijas *condición → acción* (R1, R2, R3) | Razonando: pronostica, calcula lo que falta, prioriza y reparte el presupuesto |
| **Actúa** | Levanta alertas y le pide al deliberativo cuánto comprar | Arma el plan de compras, contesta al reactivo y le ajusta los puntos de reorden |
| **¿Memoria o modelo del mundo?** | No (solo recuerda qué alertas ya envió para no repetirlas) | Sí: el modelo de pronóstico tendencia × temporada |
| **¿Se entrena?** | No, sus reglas son fijas | Se "entrena" solo cada vez que delibera, con las ventas de la base de datos |

## 1. Agente reactivo de stock

Reglas *condición → acción*:

- **R1:** si stock = 0 → alerta **AGOTADO** y solicitud **urgente** al agente deliberativo.
- **R2:** si stock ≤ punto de reorden → alerta **STOCK BAJO** y solicitud de compra.
- **R3:** si stock > punto de reorden → se retira la alerta.

Sus sensores:

- `percibirVenta(...)` escucha el evento `InventarioCambiadoEvento` que publica `VentaService` **después** de guardar la venta (`@TransactionalEventListener`).
- `revisarInventarioProgramado()` revisa todo el inventario cada 10 minutos (`@Scheduled`).

## 2. Agente deliberativo de compras

- **Creencias:**
  - las ventas por producto y mes (`JdbcHistorialVentasRepository`);
  - el stock y el precio de compra de cada producto;
  - el modelo `ModeloPronostico`, el mismo de DataMelt: **pronóstico = (a + b × mes) × índice de temporada**.
- **Metas:**
  1. que no falte ningún producto;
  2. no comprar de más;
  3. no pasarse del presupuesto.
- **Deliberación (`planificar`):**
  1. Pronostica el mes con tendencia × temporada.
  2. Calcula, para cada producto: **necesita = pronóstico + stock de seguridad − stock**, con **seguridad = 1,65 × error típico** (95 % de nivel de servicio).
  3. Ordena por prioridad: primero lo que reportó el agente reactivo y después lo que se agota en menos días.
  4. Reparte el presupuesto: compra completo, compra una parte o aplaza, y explica cada decisión.
- **Acciones:**
  - entrega el plan;
  - contesta cada solicitud del agente reactivo;
  - le envía los nuevos **puntos de reorden = demanda diaria × 7 días de entrega + seguridad**.

Si la base tiene menos de 12 meses de ventas, usa como **conocimiento previo** los índices de temporada calculados en DataMelt.

## 3. Cómo interactúan

```
 Venta o mercancía recibida
        │
        ▼
 [Agente reactivo] ── SOLICITUD_COMPRA ─────────────► [Agente deliberativo]
        │   ▲                                                │
        │   └── RESPUESTA_COMPRA (cuánto pedir y por qué) ───┤
        │   └── AJUSTE_PUNTOS_REORDEN (nuevas reglas) ───────┤
        │                                                    └── ORDEN_COMPRA (plan aprobado)
        └── SOLICITUD_MICROSERVICIO ──► [ms-inventario :8091] ── RESPUESTA_MICROSERVICIO ──┐
        ▲                                                                                  │
        └──────────────────────────────────────────────────────────────────────────────────┘
```

Los mensajes viajan por `CanalAgentes`: un agente nunca llama directamente al otro. La pantalla **Agentes de IA** muestra la conversación completa.

## 4. Diferencia con los microservicios

| Microservicio (`ms-inventario`, `ms-facturacion`) | Agente |
|---|---|
| Forma de **organizar y desplegar** el software | Entidad que **toma decisiones** |
| Pasivo: espera una petición y responde | Autónomo: actúa por iniciativa propia (eventos y tareas programadas) |
| Ejecuta una función fija | Persigue metas (deliberativo) o aplica reglas (reactivo) |

En el proyecto trabajan juntos: **el agente reactivo decide** que hay que reabastecer y **el microservicio ms-inventario ejecuta** el cálculo (`POST /api/v1/reabastecimiento`), en segundo plano y con tiempo límite. Si el microservicio está apagado, el agente sigue funcionando y lo anota una sola vez cada 5 minutos.

## 5. Memoria de los agentes (base de datos)

Lo que hacen los agentes ya no se pierde al reiniciar la app o Docker. Script: `database/04-agentes-y-compras.sql`.

| Tabla | Qué guarda |
|---|---|
| `agente_mensaje` | La conversación entre los agentes y el microservicio |
| `agente_alerta` | Las alertas activas del agente reactivo, con la respuesta del deliberativo y la de ms-inventario |
| `agente_punto_reorden` | Los puntos de reorden que el deliberativo le ajustó al reactivo |
| `orden_compra`, `detalle_orden_compra` | Los planes aprobados (con auditoría por triggers) |

Al arrancar, cada agente recupera su memoria. Si la base falla, los agentes siguen trabajando en memoria.

## 6. Cerrar el ciclo: órdenes de compra

1. En **Agentes de IA**, el botón **Aprobar plan y crear orden de compra** convierte el plan en una orden **PENDIENTE**. Un plan solo se aprueba una vez.
2. Mientras está pendiente, el deliberativo cuenta esas unidades como **en camino**: necesita = pronóstico + seguridad − stock − en camino. Así no vuelve a pedir lo mismo.
3. En **Órdenes de compra** (`/ordenes`), **Recibir** suma el stock de cada producto. El agente reactivo lo percibe y retira sus alertas (regla R3).
4. **Anular** cancela una orden pendiente sin tocar el stock.

## 7. Métricas en Grafana

El tablero *Perfumería YVI – Monitoreo* tiene una fila nueva, **Agentes de IA**:

- productos agotados y en stock bajo;
- costo, unidades y productos aplazados del último plan;
- órdenes recibidas en 24 horas;
- mensajes entre agentes por minuto;
- llamadas a ms-inventario (ok / error).

Hay dos alertas nuevas en Prometheus: `ProductosAgotadosSegunAgente` (3 o más productos agotados durante 10 minutos) y `MicroservicioInventarioSinResponder`.

Métricas: `perfumeria_agentes_alertas`, `perfumeria_agentes_mensajes_total`, `perfumeria_agentes_plan_costo_pesos`, `perfumeria_agentes_plan_unidades`, `perfumeria_agentes_plan_aplazados`, `perfumeria_agentes_ordenes_total`, `perfumeria_agentes_microservicio_total`.

## 8. API REST de los agentes

Se usa con la **sesión iniciada** (permiso de Productos) **o** desde otro sistema con la cabecera `X-API-Key`, cuyo valor es `AGENTES_API_TOKEN` del archivo `.env` (mínimo 16 caracteres; vacío = solo con sesión). Con el token no se necesita sesión ni token CSRF, y solo sirve para `/api/agentes/...`.

| Método | Ruta | Qué hace |
|---|---|---|
| GET | `/api/agentes/estado` | Resumen de los dos agentes |
| GET | `/api/agentes/alertas` | Alertas del agente reactivo |
| GET | `/api/agentes/mensajes` | Conversación entre agentes |
| GET | `/api/agentes/plan` | Último plan (lo arma si no hay) |
| GET | `/api/agentes/ordenes` | Órdenes de compra |
| POST | `/api/agentes/revisar` | El reactivo revisa todo el inventario |
| POST | `/api/agentes/planificar?presupuesto=40000000` | El deliberativo arma un plan |
| POST | `/api/agentes/plan/aprobar` | El último plan se vuelve orden de compra |
| POST | `/api/agentes/ordenes/{id}/recibir` | Recibir la mercancía (suma stock) |
| POST | `/api/agentes/ordenes/{id}/anular` | Anular una orden pendiente |

Ejemplo desde CMD:

```cmd
curl -H "X-API-Key: YviAgentes2026-CambieEsteToken" http://localhost:8080/api/agentes/estado
curl -X POST -H "X-API-Key: YviAgentes2026-CambieEsteToken" "http://localhost:8080/api/agentes/planificar?presupuesto=40000000"
```

Los errores de negocio responden **400** con `{"error": "..."}`. Las acciones hechas con token quedan en la auditoría con el usuario `api-token`.

## 9. Datos: historial limpio de DataMelt

`database/03-ventas-simuladas.sql` reemplaza las 60 ventas de ejemplo por el dataset depurado en DataMelt:

- **83.598** líneas de venta limpias, agrupadas en **37.596** ventas, de enero de 2024 a octubre de 2026;
- el stock de cada producto queda en el último valor del dataset.

Con esos datos el agente deliberativo da **los mismos resultados que DataMelt** para noviembre de 2026:

- Aqua Brisa: pronóstico 189, seguridad 39, stock 49 → **comprar 180**;
- necesidad total: **5.252 unidades**, por $105.579.000.

**Reportes de ventas** muestra las ventas **por páginas** (50 por página, de la más reciente a la más antigua). El total vendido se calcula en la base de datos con todas las ventas.

## 10. Cómo ponerlo a funcionar en Docker

La base solo ejecuta los scripts de `database/` cuando se crea por primera vez. Como tu base ya existe, carga **solo el script 04**, que no borra nada:

```cmd
cd "C:\Users\ASUS\OneDrive\Desktop\Documentos\DANIEL VILLALBA\5 SEMESTRE\PROGRAMACION JAVA\com.mycompany_perfumeriaYVI_war_1.0-SNAPSHOT"
docker compose up -d db
docker exec -i perfumeria-db mysql -uroot -pCambieEstaClaveRoot2026* < database\04-agentes-y-compras.sql
docker compose up -d --build app
```

Usa la clave `DB_ROOT_PASSWORD` de tu `.env`. Si prefieres empezar de cero, `docker compose down -v` y `docker compose up -d --build` cargan los scripts 01 a 04, pero borran lo que hayas registrado a mano.

Para el monitoreo: `docker compose --profile monitoreo up -d`.

**Conectar ms-inventario con la app en Docker.** El microservicio corre fuera de Docker y, por seguridad, solo escucha en `127.0.0.1`. Para que el contenedor lo alcance (por `host.docker.internal`), arráncalo escuchando en todas las interfaces:

```cmd
cd microservicios
set DIRECCION=0.0.0.0
desplegar.bat
```

Windows puede pedir permiso en el firewall: acepta solo para **redes privadas**. Si corres la app desde NetBeans, no hace falta: usa `http://localhost:8091`.

## 11. Demostración sugerida

1. Abre **Agentes de IA**: el deliberativo arma el plan de noviembre con un presupuesto inicial de $40.000.000 (el presupuesto es libre).
   - No alcanza para todo, así que prioriza y aplaza algunos productos.
   - Le envía al reactivo los puntos de reorden.
2. Pulsa **Revisar inventario ahora**: el reactivo aplica R1/R2, pide al deliberativo y a ms-inventario, y los dos contestan. Todo queda en *Conversación entre los agentes*.
3. Pulsa **Aprobar plan y crear orden de compra** → se abre **Órdenes de compra** con la orden pendiente.
4. Vuelve a **Planificar**: los productos de la orden aparecen **en camino** y ya no se vuelven a pedir.
5. En **Órdenes de compra**, pulsa **Recibir**: sube el stock y el reactivo retira las alertas de esos productos.
6. Muestra Grafana (fila *Agentes de IA*) y la API con `curl` y el token.
7. Reinicia la app (`docker compose restart app`): las alertas y la conversación siguen ahí.

## 12. Pruebas

```cmd
mvn test
```

- `ModeloPronosticoTest`: mínimos cuadrados, índices de temporada y conocimiento previo.
- `AgentesTest`: reglas del reactivo, deliberación con presupuesto, unidades en camino, orden de compra, memoria en la base de datos, microservicio e interacción por mensajes.
- `OrdenCompraServiceTest`: crear, recibir (suma stock y avisa al reactivo), anular.
- `VentaServiceTest`: la venta avisa al agente reactivo; reporte por páginas.
- `AutorizacionInterceptorTest`, `CsrfFiltroTest`: acceso con token a la API.
