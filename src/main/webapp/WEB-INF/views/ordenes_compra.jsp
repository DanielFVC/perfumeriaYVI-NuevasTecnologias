<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<%-- VIEW (MVVM) - Órdenes de compra generadas por el agente deliberativo. Enlazada a OrdenCompraViewModel (vm). --%>
<!DOCTYPE html>
<html lang="es">
<head>
  <title>Órdenes de compra - PerfumeríaYVI</title>
  <%@ include file="/WEB-INF/views/fragmentos/head.jspf" %>
  <style>
    details.detalle-orden summary { cursor: pointer; color: var(--yvi-iris); font-weight: 600; font-size: .85rem; }
    .justificacion { font-size: .78rem; color: var(--yvi-gris); max-width: 560px; }
  </style>
</head>
<body>
<%@ include file="/WEB-INF/views/fragmentos/barra.jspf" %>
<main class="container-fluid px-lg-5">
  <div class="tarjeta">
    <div class="d-flex flex-wrap justify-content-between align-items-center mb-2 gap-2">
      <h1 class="h4 mb-0">Órdenes de compra <span class="badge bg-secondary">${vm.pendientes} pendientes</span></h1>
      <a href="${ctx}/agentes" class="btn btn-secondary"><i class="fa-solid fa-robot me-1"></i>Volver a los agentes</a>
    </div>
    <p class="text-muted">Nacen cuando apruebas un plan del agente deliberativo. Mientras están <strong>pendientes</strong>, el agente
      las cuenta como unidades en camino; al <strong>recibirlas</strong> se suma el stock y el agente reactivo retira sus alertas.</p>
    <%@ include file="/WEB-INF/views/fragmentos/mensajes.jspf" %>
    <div class="table-responsive">
      <table class="table table-bordered table-hover">
        <thead class="table-dark">
        <tr><th>Orden</th><th>Creada</th><th>Mes</th><th>Unidades</th><th>Costo</th><th>Presupuesto</th><th>Estado</th><th>Productos</th><th>Acciones</th></tr>
        </thead>
        <tbody>
        <c:forEach var="o" items="${vm.ordenes}">
          <tr>
            <td class="fw-bold">${o.id}</td>
            <td><c:out value="${vm.fecha(o.fechaCreacion)}"/><br><span class="justificacion"><c:out value="${o.creadaPor}"/></span></td>
            <td><c:out value="${o.mes}"/></td>
            <td><fmt:formatNumber value="${o.unidades}"/></td>
            <td>$<fmt:formatNumber value="${o.costoTotal}" maxFractionDigits="0"/></td>
            <td>$<fmt:formatNumber value="${o.presupuesto}" maxFractionDigits="0"/></td>
            <td>
              <c:choose>
                <c:when test="${o.estado == 'PENDIENTE'}"><span class="badge text-bg-warning">Pendiente</span></c:when>
                <c:when test="${o.estado == 'RECIBIDA'}"><span class="badge text-bg-success">Recibida</span></c:when>
                <c:otherwise><span class="badge text-bg-secondary">Anulada</span></c:otherwise>
              </c:choose>
              <c:if test="${not empty o.fechaCierre}"><br><span class="justificacion"><c:out value="${vm.fecha(o.fechaCierre)}"/> · <c:out value="${o.cerradaPor}"/></span></c:if>
            </td>
            <td>
              <details class="detalle-orden">
                <summary>${fn:length(o.detalles)} productos</summary>
                <table class="table table-sm mt-2 mb-0">
                  <tr><th>Producto</th><th>Cantidad</th><th>Subtotal</th><th>Por qué</th></tr>
                  <c:forEach var="d" items="${o.detalles}">
                    <tr>
                      <td><c:out value="${d.producto}"/></td>
                      <td>${d.cantidad}</td>
                      <td>$<fmt:formatNumber value="${d.subtotal}" maxFractionDigits="0"/></td>
                      <td class="justificacion"><c:out value="${d.justificacion}"/></td>
                    </tr>
                  </c:forEach>
                </table>
              </details>
            </td>
            <td class="text-nowrap">
              <c:if test="${o.pendiente}">
                <form method="post" action="${ctx}/ordenes/recibir" class="d-inline"
                      onsubmit="return confirm('¿Llegó la mercancía de la orden ${o.id}? Se sumará al stock.');">
                  <%@ include file="/WEB-INF/views/fragmentos/csrf.jspf" %>
                  <input type="hidden" name="id" value="${o.id}">
                  <button type="submit" class="btn btn-success btn-sm"><i class="fa-solid fa-box-open me-1"></i>Recibir</button>
                </form>
                <form method="post" action="${ctx}/ordenes/anular" class="d-inline"
                      onsubmit="return confirm('¿Anular la orden ${o.id}?');">
                  <%@ include file="/WEB-INF/views/fragmentos/csrf.jspf" %>
                  <input type="hidden" name="id" value="${o.id}">
                  <button type="submit" class="btn btn-danger btn-sm">Anular</button>
                </form>
              </c:if>
            </td>
          </tr>
        </c:forEach>
        <c:if test="${empty vm.ordenes}">
          <tr><td colspan="9" class="text-center text-muted">Aún no hay órdenes. Aprueba un plan en la pantalla de agentes.</td></tr>
        </c:if>
        </tbody>
      </table>
    </div>
  </div>
</main>
<%@ include file="/WEB-INF/views/fragmentos/scripts.jspf" %>
</body>
</html>
