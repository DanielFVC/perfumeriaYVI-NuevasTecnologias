<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<%-- VIEW (MVVM) - Agentes de IA: agente reactivo de stock y agente deliberativo de compras. Enlazada a AgentesViewModel (vm). --%>
<!DOCTYPE html>
<html lang="es">
<head>
  <title>Agentes de IA - PerfumeríaYVI</title>
  <%@ include file="/WEB-INF/views/fragmentos/head.jspf" %>
  <style>
    .agente { border: 1px solid var(--yvi-linea); border-radius: 12px; padding: 22px; height: 100%; background: #fff; }
    .agente h2 { font-family: var(--yvi-serif); font-size: 1.4rem; margin: 0 0 4px; }
    .tipo-agente { display: inline-block; font-size: .72rem; font-weight: 700; letter-spacing: .04em; text-transform: uppercase;
                   border-radius: 999px; padding: 2px 10px; margin-bottom: 10px; }
    .tipo-reactivo { background: #FBF3E3; color: #6E4F17; }
    .tipo-deliberativo { background: var(--yvi-iris-tenue); color: var(--yvi-iris-osc); }
    .ciclo { font-size: .85rem; color: var(--yvi-gris); }
    .ciclo dt { color: var(--yvi-ciruela); font-weight: 700; font-size: .8rem; margin-top: 8px; }
    .dato { font-family: var(--yvi-serif); font-size: 1.5rem; font-weight: 600; color: var(--yvi-ciruela); line-height: 1.1; }
    .dato-etiqueta { font-size: .75rem; color: var(--yvi-gris); }
    .mensaje-agente { border-left: 4px solid var(--yvi-iris); background: #FAF9FB; border-radius: 8px; padding: 10px 14px; margin-bottom: 10px; }
    .mensaje-agente.de-reactivo { border-left-color: var(--yvi-ambar); }
    .mensaje-agente.de-microservicio { border-left-color: #3F7A5C; }
    .mensaje-agente .meta { font-size: .75rem; color: var(--yvi-gris); }
    .justificacion { font-size: .78rem; color: var(--yvi-gris); max-width: 520px; }
  </style>
</head>
<body>
<%@ include file="/WEB-INF/views/fragmentos/barra.jspf" %>
<main class="container-fluid px-lg-5">
  <div class="tarjeta">
    <div class="d-flex flex-wrap justify-content-between align-items-center mb-2 gap-2">
      <h1 class="h4 mb-0">Agentes de IA del inventario</h1>
      <div class="d-flex flex-wrap gap-2">
        <a href="${ctx}/ordenes" class="btn btn-outline-primary"><i class="fa-solid fa-truck-ramp-box me-1"></i>Órdenes de compra</a>
        <a href="${ctx}/index" class="btn btn-secondary">Volver al inicio</a>
      </div>
    </div>
    <p class="text-muted">Dos agentes autónomos que trabajan juntos: el <strong>reactivo</strong> vigila el stock con reglas fijas
      y le avisa al <strong>deliberativo</strong>, que razona con el pronóstico de demanda y el presupuesto para decidir qué comprar.</p>
    <%@ include file="/WEB-INF/views/fragmentos/mensajes.jspf" %>

    <div class="row g-3 mb-4">
      <div class="col-12 col-lg-6">
        <section class="agente">
          <span class="tipo-agente tipo-reactivo">Agente reactivo</span>
          <h2>Vigilante de stock</h2>
          <dl class="ciclo mb-3">
            <dt>Percibe</dt><dd class="mb-0">Cada venta registrada, corregida o anulada, y una revisión del inventario cada 10 minutos.</dd>
            <dt>Decide (reglas condición → acción)</dt>
            <dd class="mb-0"><ul class="mb-0 ps-3"><c:forEach var="r" items="${vm.reglas}"><li><c:out value="${r}"/></li></c:forEach></ul></dd>
            <dt>Actúa</dt><dd class="mb-0">Levanta la alerta, le pide al agente deliberativo cuánto comprar y le pide el cálculo de reabastecimiento al microservicio
              <strong>ms-inventario</strong> (<c:out value="${vm.microservicioHabilitado ? vm.urlMicroservicio : 'deshabilitado'}"/>).</dd>
          </dl>
          <div class="row text-center g-2 mb-3">
            <div class="col-4"><div class="dato">${fn:length(vm.alertas)}</div><div class="dato-etiqueta">alertas activas</div></div>
            <div class="col-4"><div class="dato">${vm.percepciones}</div><div class="dato-etiqueta">percepciones</div></div>
            <div class="col-4"><div class="dato">${vm.puntosAjustados}</div><div class="dato-etiqueta">puntos de reorden ajustados</div></div>
          </div>
          <div class="d-flex flex-wrap align-items-center gap-2">
            <form method="post" action="${ctx}/agentes/revisar" class="m-0">
              <%@ include file="/WEB-INF/views/fragmentos/csrf.jspf" %>
              <button type="submit" class="btn btn-primary btn-sm"><i class="fa-solid fa-eye me-1"></i>Revisar inventario ahora</button>
            </form>
            <span class="dato-etiqueta">Última revisión completa: <c:out value="${vm.ultimaRevision}"/></span>
          </div>
        </section>
      </div>
      <div class="col-12 col-lg-6">
        <section class="agente">
          <span class="tipo-agente tipo-deliberativo">Agente deliberativo</span>
          <h2>Planificador de compras</h2>
          <dl class="ciclo mb-3">
            <dt>Creencias</dt><dd class="mb-0">Ventas de ${vm.plan.mesesHistoria()} meses, stock y precio de compra; pronóstico tendencia × temporada (<c:out value="${vm.plan.fuenteTemporada()}"/>).</dd>
            <dt>Metas</dt>
            <dd class="mb-0"><ul class="mb-0 ps-3"><c:forEach var="m" items="${vm.metas}"><li><c:out value="${m}"/></li></c:forEach></ul></dd>
            <dt>Actúa</dt><dd class="mb-0">Arma el plan, contesta al agente reactivo y le ajusta los puntos de reorden (${vm.diasEntrega} días de entrega).</dd>
          </dl>
          <c:if test="${not empty vm.plan}">
            <div class="row text-center g-2 mb-3">
              <div class="col-4"><div class="dato">${vm.plan.unidadesPlan()}</div><div class="dato-etiqueta">unidades a comprar en <c:out value="${vm.mesPlan}"/></div></div>
              <div class="col-4"><div class="dato">$<fmt:formatNumber value="${vm.plan.costoPlan() / 1000000}" maxFractionDigits="1"/> M</div><div class="dato-etiqueta">costo del plan</div></div>
              <div class="col-4"><div class="dato">$<fmt:formatNumber value="${vm.plan.costoNecesario() / 1000000}" maxFractionDigits="1"/> M</div><div class="dato-etiqueta">costo de comprar todo</div></div>
            </div>
          </c:if>
          <form method="post" action="${ctx}/agentes/planificar" class="row g-2 align-items-end m-0">
            <%@ include file="/WEB-INF/views/fragmentos/csrf.jspf" %>
            <div class="col">
              <label for="presupuesto" class="form-label">Presupuesto de compra (COP, valor libre)</label>
              <input type="number" class="form-control" id="presupuesto" name="presupuesto" min="1" step="1"
                     value="<fmt:formatNumber value='${vm.presupuesto}' groupingUsed='false' maxFractionDigits='0'/>" required>
            </div>
            <div class="col-auto">
              <button type="submit" class="btn btn-primary"><i class="fa-solid fa-brain me-1"></i>Planificar</button>
            </div>
          </form>
        </section>
      </div>
    </div>

    <c:if test="${not empty vm.plan}">
      <h2 class="h6 mb-2">Cómo razonó el agente deliberativo</h2>
      <ol class="mb-4">
        <c:forEach var="paso" items="${vm.razonamiento}"><li><c:out value="${fn:substringAfter(paso, '. ')}"/></li></c:forEach>
      </ol>
    </c:if>

    <h2 class="h6 mb-2">Alertas del agente reactivo <span class="badge bg-secondary">${fn:length(vm.alertas)}</span></h2>
    <div class="table-responsive mb-4">
      <table class="table table-bordered table-hover">
        <thead class="table-dark">
        <tr><th>Producto</th><th>Nivel</th><th>Stock</th><th>Punto de reorden</th><th>Regla que se disparó</th><th>Respuesta del deliberativo</th><th>Respuesta de ms-inventario</th></tr>
        </thead>
        <tbody>
        <c:forEach var="a" items="${vm.alertas}">
          <tr class="${a.agotado ? 'table-warning' : ''}">
            <td><c:out value="${a.producto}"/></td>
            <td><span class="badge ${a.agotado ? 'text-bg-danger' : 'text-bg-warning'}">${a.agotado ? 'Agotado' : 'Stock bajo'}</span></td>
            <td class="fw-bold">${a.stock}</td>
            <td>${a.puntoReorden}</td>
            <td class="justificacion"><c:out value="${a.regla}"/></td>
            <td class="justificacion">
              <c:choose>
                <c:when test="${not empty a.cantidadSugerida}"><strong>Pedir ${a.cantidadSugerida} und.</strong> <c:out value="${a.respuesta}"/></c:when>
                <c:otherwise>Esperando respuesta…</c:otherwise>
              </c:choose>
            </td>
            <td class="justificacion"><c:out value="${empty a.respuestaMicroservicio ? 'Esperando respuesta…' : a.respuestaMicroservicio}"/></td>
          </tr>
        </c:forEach>
        <c:if test="${empty vm.alertas}">
          <tr><td colspan="7" class="text-center text-muted">Sin alertas: todo el stock está por encima de su punto de reorden.</td></tr>
        </c:if>
        </tbody>
      </table>
    </div>

    <c:if test="${not empty vm.plan}">
      <div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
      <h2 class="h6 mb-0">Plan de compras de <c:out value="${vm.mesPlan}"/>
        <span class="badge bg-secondary">${vm.plan.productosCompletos()} completos · ${vm.plan.productosParciales()} parciales · ${vm.plan.productosAplazados()} aplazados</span></h2>
        <c:choose>
          <c:when test="${not empty vm.ordenDelPlan}">
            <a href="${ctx}/ordenes" class="btn btn-outline-primary btn-sm"><i class="fa-solid fa-check me-1"></i>Aprobado: orden ${vm.ordenDelPlan}</a>
          </c:when>
          <c:when test="${vm.plan.unidadesPlan() > 0}">
            <form method="post" action="${ctx}/agentes/aprobar" class="m-0"
                  onsubmit="return confirm('¿Aprobar el plan y crear la orden de compra?');">
              <%@ include file="/WEB-INF/views/fragmentos/csrf.jspf" %>
              <button type="submit" class="btn btn-success btn-sm"><i class="fa-solid fa-file-signature me-1"></i>Aprobar plan y crear orden de compra</button>
            </form>
          </c:when>
        </c:choose>
      </div>
      <div class="table-responsive mb-4">
        <table class="table table-bordered table-hover">
          <thead class="table-dark">
          <tr><th>#</th><th>Producto</th><th>Stock</th><th>En camino</th><th>Pronóstico</th><th>Seguridad</th><th>Necesita</th><th>Comprar</th><th>Costo</th><th>Decisión</th><th>Por qué</th></tr>
          </thead>
          <tbody>
          <c:forEach var="l" items="${vm.lineasConCompra}">
            <tr>
              <td>${l.prioridad()}</td>
              <td><c:out value="${l.producto()}"/><c:if test="${l.urgente()}"> <span class="badge text-bg-warning">reportado</span></c:if></td>
              <td>${l.stock()}</td>
              <td>${l.enCamino()}</td>
              <td>${l.pronostico()}</td>
              <td>${l.stockSeguridad()}</td>
              <td>${l.necesidad()}</td>
              <td class="fw-bold">${l.comprar()}</td>
              <td>$<fmt:formatNumber value="${l.costo()}" maxFractionDigits="0"/></td>
              <td>
                <c:choose>
                  <c:when test="${l.decision() == 'COMPRAR'}"><span class="badge text-bg-success">Comprar</span></c:when>
                  <c:when test="${l.decision() == 'COMPRAR_PARCIAL'}"><span class="badge text-bg-warning">Parcial</span></c:when>
                  <c:otherwise><span class="badge text-bg-danger">Aplazar</span></c:otherwise>
                </c:choose>
              </td>
              <td class="justificacion"><c:out value="${l.justificacion()}"/></td>
            </tr>
          </c:forEach>
          <c:if test="${empty vm.lineasConCompra}">
            <tr><td colspan="11" class="text-center text-muted">El stock alcanza para todo el mes: no hay que comprar.</td></tr>
          </c:if>
          </tbody>
        </table>
      </div>
    </c:if>

    <h2 class="h6 mb-2">Conversación entre los agentes</h2>
    <c:forEach var="m" items="${vm.mensajes}">
      <div class="mensaje-agente ${vm.deReactivo(m) ? 'de-reactivo' : (vm.deMicroservicio(m) ? 'de-microservicio' : '')}">
        <div class="meta"><c:out value="${vm.hora(m)}"/> · <strong><c:out value="${m.de()}"/></strong> → <c:out value="${m.para()}"/>
          · <span class="badge bg-secondary"><c:out value="${m.tipo()}"/></span>
          <c:if test="${not empty m.producto()}"> · <c:out value="${m.producto()}"/></c:if></div>
        <div><c:out value="${m.contenido()}"/></div>
      </div>
    </c:forEach>
    <c:if test="${empty vm.mensajes}"><p class="text-muted">Aún no se han enviado mensajes.</p></c:if>
  </div>
</main>
<%@ include file="/WEB-INF/views/fragmentos/scripts.jspf" %>
</body>
</html>
