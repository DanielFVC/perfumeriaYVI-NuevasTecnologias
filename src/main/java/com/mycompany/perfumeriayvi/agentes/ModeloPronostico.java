package com.mycompany.perfumeriayvi.agentes;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Modelo interno del agente deliberativo: pronóstico de demanda TENDENCIA × TEMPORADA.
 *
 * Es el mismo modelo que se validó en DataMelt (prediccion_demanda.py, error 12,4 % frente a 21,9 % del
 * promedio simple):
 * <ol>
 *   <li>Tendencia: recta {@code a + b × mes} por producto, por mínimos cuadrados.</li>
 *   <li>Índice de temporada por categoría y mes del año: promedio de venta real ÷ tendencia,
 *       ajustado para que el año promedie 1.</li>
 *   <li>Tendencia final sobre las ventas sin temporada y error típico de cada producto.</li>
 *   <li>Pronóstico = (a + b × mes) × índice de temporada.</li>
 * </ol>
 * Si todavía no hay un año completo de ventas, usa como conocimiento previo los índices que se
 * calcularon en DataMelt con las 100.000 ventas simuladas.
 */
public final class ModeloPronostico {

    /** Índices de temporada calculados en DataMelt (ene … dic) por categoría: conocimiento previo. */
    static final Map<String, double[]> CONOCIMIENTO_PREVIO = Map.ofEntries(
            Map.entry("Aceites", new double[]{0.96, 1.12, 0.87, 1.03, 0.92, 0.93, 1.04, 1.11, 1.01, 0.86, 0.92, 1.23}),
            Map.entry("Bienestar", new double[]{1.41, 1.10, 1.10, 1.03, 0.94, 0.93, 0.92, 0.94, 0.98, 0.96, 0.88, 0.80}),
            Map.entry("Body splash", new double[]{0.63, 1.05, 0.74, 0.83, 1.50, 0.85, 0.81, 0.79, 1.31, 0.85, 1.01, 1.63}),
            Map.entry("Cabello", new double[]{0.85, 0.99, 0.92, 0.96, 1.12, 1.00, 1.00, 0.99, 0.95, 0.93, 1.13, 1.16}),
            Map.entry("Cuerpo", new double[]{0.95, 1.04, 1.00, 0.90, 1.05, 0.87, 0.97, 1.01, 1.04, 1.00, 1.04, 1.14}),
            Map.entry("Cuidado facial", new double[]{1.10, 0.92, 0.93, 0.90, 0.89, 1.06, 1.06, 0.89, 0.99, 1.01, 1.03, 1.22}),
            Map.entry("Empaques", new double[]{0.65, 0.90, 0.78, 0.77, 1.48, 0.88, 0.74, 0.84, 1.18, 0.87, 1.04, 1.86}),
            Map.entry("Higiene", new double[]{0.98, 0.91, 1.00, 0.94, 1.08, 0.93, 0.99, 1.06, 0.94, 0.95, 1.00, 1.19}),
            Map.entry("Joyería", new double[]{0.68, 1.02, 0.79, 0.83, 1.42, 0.82, 0.73, 0.80, 1.29, 0.86, 0.90, 1.86}),
            Map.entry("Kits", new double[]{0.66, 0.84, 0.70, 0.80, 1.65, 0.83, 0.83, 0.77, 1.30, 0.79, 1.06, 1.77}),
            Map.entry("Maquillaje", new double[]{0.98, 0.99, 0.90, 0.95, 1.06, 0.94, 1.03, 0.93, 0.98, 1.10, 0.95, 1.19}),
            Map.entry("Original", new double[]{0.66, 1.01, 0.87, 0.80, 1.38, 0.76, 0.77, 0.75, 1.19, 0.82, 0.99, 2.00}),
            Map.entry("Preparado", new double[]{0.63, 1.02, 0.78, 0.78, 1.44, 0.89, 0.77, 0.81, 1.24, 0.86, 1.12, 1.67}),
            Map.entry("Réplica Triple A", new double[]{0.67, 0.97, 0.81, 0.84, 1.44, 0.84, 0.81, 0.72, 1.30, 0.87, 1.03, 1.71}));

    private static final double[] SIN_TEMPORADA = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
    /** Meses mínimos de historia para calcular los índices de temporada con los datos propios. */
    static final int MESES_MINIMOS_TEMPORADA = 12;

    /** Recta de tendencia y = a + b·x. */
    public record Recta(double a, double b) {
        public double valor(double x) {
            return a + b * x;
        }
    }

    /** Lo que el modelo aprendió de un producto. */
    public record ParametrosProducto(int idProducto, String categoria, double a, double b, double errorTipico) {
    }

    /** Resultado de pronosticar un producto en un mes. */
    public record Pronostico(double tendencia, double indice, double unidades) {
    }

    private final YearMonth inicio;
    private final int meses;
    private final Map<Integer, ParametrosProducto> parametros;
    private final Map<String, double[]> indices;
    private final Set<String> categoriasConConocimientoPrevio;

    private ModeloPronostico(YearMonth inicio, int meses, Map<Integer, ParametrosProducto> parametros,
                             Map<String, double[]> indices, Set<String> categoriasConConocimientoPrevio) {
        this.inicio = inicio;
        this.meses = meses;
        this.parametros = parametros;
        this.indices = indices;
        this.categoriasConConocimientoPrevio = categoriasConConocimientoPrevio;
    }

    /** Mínimos cuadrados: b = Σ(x−x̄)(y−ȳ) / Σ(x−x̄)², a = ȳ − b·x̄. */
    public static Recta recta(double[] x, double[] y) {
        int n = x.length;
        if (n == 0) {
            return new Recta(0, 0);
        }
        double mx = 0, my = 0;
        for (int i = 0; i < n; i++) {
            mx += x[i];
            my += y[i];
        }
        mx /= n;
        my /= n;
        double sxx = 0, sxy = 0;
        for (int i = 0; i < n; i++) {
            sxx += (x[i] - mx) * (x[i] - mx);
            sxy += (x[i] - mx) * (y[i] - my);
        }
        double b = sxx > 0 ? sxy / sxx : 0;
        return new Recta(my - b * mx, b);
    }

    /**
     * "Entrena" el modelo con el historial: aprende a, b, índices de temporada y error típico.
     *
     * @param categorias       id de producto → categoría
     * @param ventas           unidades vendidas por producto y mes
     * @param ultimoMesCerrado último mes completo que se toma como historia
     */
    public static ModeloPronostico entrenar(Map<Integer, String> categorias, List<VentaMensual> ventas,
                                            YearMonth ultimoMesCerrado) {
        Map<Integer, Map<YearMonth, Integer>> unidades = new HashMap<>();
        YearMonth inicio = ultimoMesCerrado;
        for (VentaMensual v : ventas) {
            if (v.mes().isAfter(ultimoMesCerrado)) {
                continue;
            }
            unidades.computeIfAbsent(v.idProducto(), k -> new HashMap<>()).merge(v.mes(), v.unidades(), Integer::sum);
            if (v.mes().isBefore(inicio)) {
                inicio = v.mes();
            }
        }
        int meses = (int) ChronoUnit.MONTHS.between(inicio, ultimoMesCerrado) + 1;
        double[] t = new double[meses];
        for (int i = 0; i < meses; i++) {
            t[i] = i;
        }
        final YearMonth primerMes = inicio;

        // 1. Tendencia inicial y razones venta / tendencia por categoría y mes del año
        Map<String, List<List<Double>>> razones = new HashMap<>();
        Map<Integer, double[]> series = new HashMap<>();
        for (Map.Entry<Integer, String> p : categorias.entrySet()) {
            Map<YearMonth, Integer> porMes = unidades.getOrDefault(p.getKey(), Map.of());
            double[] y = new double[meses];
            for (int i = 0; i < meses; i++) {
                y[i] = porMes.getOrDefault(primerMes.plusMonths(i), 0);
            }
            series.put(p.getKey(), y);
            Recta inicial = recta(t, y);
            List<List<Double>> porMesDelAnio = razones.computeIfAbsent(p.getValue(), k -> nuevaLista());
            for (int i = 0; i < meses; i++) {
                double nivel = inicial.valor(i);
                if (nivel > 0) {
                    porMesDelAnio.get(primerMes.plusMonths(i).getMonthValue() - 1).add(y[i] / nivel);
                }
            }
        }

        // 2. Índices de temporada por categoría (promedio = 1) o conocimiento previo
        Map<String, double[]> indices = new HashMap<>();
        Set<String> previos = new HashSet<>();
        for (String categoria : new HashSet<>(categorias.values())) {
            List<List<Double>> r = razones.get(categoria);
            boolean completo = meses >= MESES_MINIMOS_TEMPORADA && r.stream().noneMatch(List::isEmpty);
            if (completo) {
                double[] valores = new double[12];
                double suma = 0;
                for (int k = 0; k < 12; k++) {
                    valores[k] = r.get(k).stream().mapToDouble(Double::doubleValue).average().orElse(1);
                    suma += valores[k];
                }
                for (int k = 0; k < 12; k++) {
                    valores[k] = valores[k] / (suma / 12);
                }
                indices.put(categoria, valores);
            } else {
                indices.put(categoria, CONOCIMIENTO_PREVIO.getOrDefault(categoria, SIN_TEMPORADA));
                previos.add(categoria);
            }
        }

        // 3. Tendencia final sin temporada y error típico (desviación de los residuos)
        Map<Integer, ParametrosProducto> parametros = new HashMap<>();
        for (Map.Entry<Integer, String> p : categorias.entrySet()) {
            double[] y = series.get(p.getKey());
            double[] idx = indices.get(p.getValue());
            double[] sinTemporada = new double[meses];
            for (int i = 0; i < meses; i++) {
                sinTemporada[i] = y[i] / idx[primerMes.plusMonths(i).getMonthValue() - 1];
            }
            Recta recta = recta(t, sinTemporada);
            double sumaCuadrados = 0;
            for (int i = 0; i < meses; i++) {
                double residuo = y[i] - recta.valor(i) * idx[primerMes.plusMonths(i).getMonthValue() - 1];
                sumaCuadrados += residuo * residuo;
            }
            double errorTipico = Math.sqrt(sumaCuadrados / Math.max(1, meses - 2));
            parametros.put(p.getKey(), new ParametrosProducto(p.getKey(), p.getValue(), recta.a(), recta.b(), errorTipico));
        }
        return new ModeloPronostico(primerMes, meses, parametros, indices, previos);
    }

    private static List<List<Double>> nuevaLista() {
        List<List<Double>> lista = new ArrayList<>();
        for (int k = 0; k < 12; k++) {
            lista.add(new ArrayList<>());
        }
        return lista;
    }

    /** Pronóstico = (a + b × mes) × índice de temporada del mes del año. */
    public Pronostico pronosticar(int idProducto, YearMonth mes) {
        ParametrosProducto p = parametros.get(idProducto);
        if (p == null) {
            return new Pronostico(0, 1, 0);
        }
        long numeroMes = ChronoUnit.MONTHS.between(inicio, mes);
        double tendencia = p.a() + p.b() * numeroMes;
        double indice = indices.get(p.categoria())[mes.getMonthValue() - 1];
        return new Pronostico(tendencia, indice, Math.max(0, tendencia * indice));
    }

    public ParametrosProducto parametros(int idProducto) {
        return parametros.get(idProducto);
    }

    public double[] indices(String categoria) {
        return indices.getOrDefault(categoria, SIN_TEMPORADA).clone();
    }

    public boolean usaConocimientoPrevio(String categoria) {
        return categoriasConConocimientoPrevio.contains(categoria);
    }

    public YearMonth getInicio() { return inicio; }
    public int getMeses() { return meses; }
}
