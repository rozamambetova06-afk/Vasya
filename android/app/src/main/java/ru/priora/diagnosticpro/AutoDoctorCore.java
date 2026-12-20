package ru.priora.diagnosticpro;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Brand-neutral diagnostic foundation.
 *
 * This class deliberately separates raw evidence from diagnostic hypotheses.
 * It does not claim that a DTC identifies a failed component and it never
 * performs actuator tests, coding, clearing, or ECU programming.
 */
public final class AutoDoctorCore {
    private AutoDoctorCore() {}

    public enum LinkState { DISCONNECTED, ADAPTER_ONLY, ECU_CONFIRMED, UNSUPPORTED }

    public static final class VehicleProfile {
        public final String make, model, year, engine, ecu;
        public VehicleProfile(String make, String model, String year,
                              String engine, String ecu) {
            this.make = safe(make); this.model = safe(model); this.year = safe(year);
            this.engine = safe(engine); this.ecu = safe(ecu);
        }
        private static String safe(String s) { return s == null ? "" : s.trim(); }
        public String displayName() {
            String name = (make + " " + model).trim();
            if (!year.isEmpty()) name += " (" + year + ")";
            if (!engine.isEmpty()) name += " • " + engine;
            return name.isEmpty() ? "Автомобиль не идентифицирован" : name;
        }
    }

    public static final class Finding {
        public final String code, title, explanation;
        public final List<String> checks;
        public final int confidencePercent;
        Finding(String code, String title, String explanation,
                List<String> checks, int confidencePercent) {
            this.code = code; this.title = title; this.explanation = explanation;
            this.checks = Collections.unmodifiableList(checks);
            this.confidencePercent = confidencePercent;
        }
    }

    /** Parse only standard four-byte DTC payloads from a positive Mode 03/07/0A response. */
    public static List<String> parseDtcs(String response, String positiveService) {
        if (response == null || positiveService == null) return Collections.emptyList();
        String hex = response.toUpperCase(Locale.US).replaceAll("[^0-9A-F]", "");
        String marker = positiveService.toUpperCase(Locale.US);
        int start = hex.indexOf(marker);
        if (start < 0) return Collections.emptyList();
        String payload = hex.substring(start + marker.length());
        List<String> result = new ArrayList<>();
        for (int i = 0; i + 4 <= payload.length(); i += 4) {
            String raw = payload.substring(i, i + 4);
            if ("0000".equals(raw)) continue;
            int first = Integer.parseInt(raw.substring(0, 1), 16);
            char family = new char[]{'P','C','B','U'}[first >> 2];
            int second = ((first & 3) << 2) | Integer.parseInt(raw.substring(1, 2), 16);
            result.add(String.format(Locale.US, "%c%X%s", family, second, raw.substring(2)));
        }
        return result;
    }

    /** Decode selected standard Mode 01 PIDs; absent/short frames are omitted. */
    public static String decodePid(String pid, String response) {
        if (pid == null || response == null) return "";
        String h = response.toUpperCase(Locale.US).replaceAll("[^0-9A-F]", "");
        int p = h.indexOf("41" + pid.toUpperCase(Locale.US));
        if (p < 0 || h.length() < p + 6) return "";
        int a = Integer.parseInt(h.substring(p + 4, p + 6), 16);
        int b = h.length() >= p + 8 ? Integer.parseInt(h.substring(p + 6, p + 8), 16) : 0;
        switch (pid.toUpperCase(Locale.US)) {
            case "05": return "Температура ОЖ: " + (a - 40) + " °C";
            case "0C": return "Обороты двигателя: " + ((a * 256 + b) / 4) + " об/мин";
            case "0D": return "Скорость: " + a + " км/ч";
            case "0F": return "Температура воздуха на впуске: " + (a - 40) + " °C";
            case "11": return String.format(Locale.US, "Положение дросселя: %.1f%%", a * 100.0 / 255.0);
            case "42": return String.format(Locale.US, "Напряжение ЭБУ: %.2f В", (a * 256 + b) / 1000.0);
            default: return "";
        }
    }

    /**
     * Evidence-led starter rules. Confidence is intentionally modest:
     * a DTC is a direction for testing, not proof of a failed part.
     */
    public static Finding analyzeDtc(String code) {
        if (code == null) return unknown("");
        String c = code.trim().toUpperCase(Locale.US);
        List<String> checks = new ArrayList<>();
        if ("P0336".equals(c)) {
            checks.add("Сохранить freeze-frame и проверить, при каких условиях появился код.");
            checks.add("Осмотреть разъём, питание/массу (если предусмотрены) и жгут датчика коленвала.");
            checks.add("Проверить задающий диск, крепление и зазор по документации конкретного двигателя.");
            checks.add("Сопоставить сигнал датчика с эталоном осциллографом.");
            return new Finding(c, "Диапазон/характеристика сигнала коленвала",
                    "Код указывает на проблему правдоподобия сигнала; сам по себе не доказывает неисправность датчика.",
                    checks, 35);
        }
        if ("P0507".equals(c)) {
            checks.add("Сравнить заданные и фактические обороты, если ЭБУ предоставляет оба параметра.");
            checks.add("Проверить подсос воздуха и герметичность впуска.");
            checks.add("Осмотреть дроссельный узел и проверить его адаптацию по процедуре производителя.");
            checks.add("Проверить исполнительный механизм холостого хода, если он установлен.");
            return new Finding(c, "Обороты холостого хода выше ожидаемых",
                    "Возможны подсос воздуха, загрязнение/адаптация дросселя или проблема управления холостым ходом.",
                    checks, 40);
        }
        return unknown(c);
    }

    private static Finding unknown(String code) {
        List<String> checks = new ArrayList<>();
        checks.add("Уточнить марку, модель, год, двигатель и идентификатор ЭБУ.");
        checks.add("Сохранить стоп-кадр и прочитать текущие и ожидающие коды.");
        checks.add("Проверить заводскую документацию и измерить цепь до замены деталей.");
        return new Finding(code, "Требуется дополнительная диагностика",
                "Недостаточно данных для достоверного вывода. Не заменяйте детали только по коду.",
                checks, 10);
    }

    private static String safe(String value) { return value == null ? "" : value; }
}
