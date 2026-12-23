package ru.priora.diagnosticpro;

import java.util.*;
import java.util.regex.*;

/**
 * Deterministic OBD-II diagnostic reasoning for LADA Priora.
 * It reports evidence and test directions, never treats an unsupported PID as a fault
 * and never claims that a trouble code proves a component has failed.
 */
public final class DiagnosisEngine {
    private DiagnosisEngine() {}

    private static final class Snapshot {
        final Map<String, double[]> pid = new HashMap<>();
        final Set<String> dtc = new LinkedHashSet<>();
        final List<String> notes = new ArrayList<>();
    }

    public static String analyze(String raw) {
        Snapshot s = parse(raw == null ? "" : raw);
        StringBuilder out = new StringBuilder();
        out.append("ДИАГНОСТИЧЕСКОЕ ЯДРО — АНАЛИЗ ПРИЧИН\n");
        if (s.pid.isEmpty() && s.dtc.isEmpty()) {
            return out.append("Недостаточно данных для оценки причин. Нет распознанных положительных ответов ЭБУ. ")
                .append("Проверьте связь с ЭБУ; NO DATA/UNABLE TO CONNECT не являются неисправностями автомобиля.\n")
                .append("Рекомендация: сначала добиться устойчивого ответа на 010C (обороты) и 0105 (температура ОЖ).").toString();
        }

        out.append("Получено параметров: ").append(s.pid.size())
            .append("; кодов DTC: ").append(s.dtc.size()).append("\n");
        if (!s.dtc.isEmpty()) {
            out.append("\nКОДЫ НЕИСПРАВНОСТЕЙ:\n");
            for (String code : s.dtc) {
                out.append("• ").append(code).append(" — ").append(dtcMeaning(code)).append("\n")
                   .append("  Важно: код указывает на цепь/условие, а не доказывает неисправность конкретной детали. ")
                   .append(dtcCheck(code)).append("\n");
            }
        } else {
            out.append("Распознанных кодов DTC в полученных ответах нет. Это не исключает перемежающиеся неисправности.\n");
        }

        List<String> findings = new ArrayList<>();
        double[] voltage = s.pid.get("42");
        if (voltage != null) {
            double v = voltage[0];
            if (v < 11.5) findings.add("НИЗКОЕ НАПРЯЖЕНИЕ ЭБУ (" + fmt(v) + " В). Возможны разряженная АКБ, плохие клеммы/масса или просадка питания. Проверить напряжение мультиметром на АКБ и падение напряжения под нагрузкой; показание PID само по себе не локализует причину.");
            else if (v > 15.2) findings.add("ПОВЫШЕННОЕ НАПРЯЖЕНИЕ ЭБУ (" + fmt(v) + " В). Проверить систему зарядки, регулятор напряжения, массы и измерить напряжение непосредственно на АКБ.");
            else out.append("Напряжение ЭБУ: ").append(fmt(v)).append(" В — в обычном диапазоне для данного снимка; это не заменяет измерение на АКБ.\n");
        }

        double[] ect = s.pid.get("05");
        if (ect != null) {
            double t = ect[0];
            if (t < -30 || t > 125)
                findings.add("НЕДОСТОВЕРНОЕ/КРАЙНЕЕ ЗНАЧЕНИЕ температуры ОЖ (" + fmt(t) + " °C). Проверить датчик, разъём, проводку и опорную массу; сначала сравнить с температурой окружающей среды на холодном моторе.");
            else out.append("Температура ОЖ: ").append(fmt(t)).append(" °C. Для оценки смеси и холостого хода важно знать, прогрет ли двигатель.\n");
        }

        double[] st = s.pid.get("06"), lt = s.pid.get("07"), fs = s.pid.get("03");
        if (st != null || lt != null) {
            double trim = (st == null ? 0 : st[0]) + (lt == null ? 0 : lt[0]);
            boolean closedLoop = fs != null && (fs[0] == 2 || fs[0] == 16);
            boolean warm = ect != null && ect[0] >= 70;
            if (closedLoop && warm && Math.abs(trim) >= 15) {
                findings.add("ЗНАЧИТЕЛЬНАЯ СУММАРНАЯ КОРРЕКЦИЯ ТОПЛИВА B1 (" + fmt(trim) + "%) на прогретом моторе в замкнутом контуре. " +
                    (trim > 0 ? "ЭБУ добавляет топливо: проверить подсос воздуха, давление топлива, форсунки и достоверность MAF/MAP." :
                    "ЭБУ убирает топливо: проверить повышенное давление топлива, форсунки на подтекание, продувку адсорбера и MAF/MAP.") +
                    " Нужны повторные замеры на холостом ходу и при повышенных оборотах; один снимок не подтверждает виновную деталь.");
            } else {
                out.append("Коррекции топлива: ");
                if (st != null) out.append("STFT B1 ").append(fmt(st[0])).append("% ");
                if (lt != null) out.append("LTFT B1 ").append(fmt(lt[0])).append("% ");
                out.append("— для вывода нужны режим замкнутого контура и прогретый двигатель; ");
                if (!closedLoop) out.append("замкнутый контур не подтверждён; ");
                if (!warm) out.append("температура прогрева не подтверждена; ");
                out.append("по этому снимку причина не устанавливается.\n");
            }
        }

        double[] rpm = s.pid.get("0C"), tps = s.pid.get("11"), map = s.pid.get("0B"), maf = s.pid.get("10");
        if (rpm != null) out.append("Обороты: ").append(fmt(rpm[0])).append(" об/мин. Для поиска плавающих оборотов нужна серия замеров, не один ответ.\n");
        if (tps != null) out.append("Положение дросселя по PID: ").append(fmt(tps[0])).append("%. Одно значение не показывает заедание; нужен плавный график при открытии заслонки.\n");
        if (map != null) out.append("MAP: ").append(fmt(map[0])).append(" кПа. Оценивать только с учётом оборотов, нагрузки и атмосферного давления.\n");
        if (maf != null) out.append("MAF: ").append(fmt(maf[0])).append(" г/с. Оценивать только с учётом оборотов и нагрузки; универсальный порог для всех ЭБУ Priora не применяется.\n");

        addDtcCorrelations(s, findings);
        if (!findings.isEmpty()) {
            out.append("\nВЕРОЯТНЫЕ НАПРАВЛЕНИЯ ПРОВЕРКИ (не окончательный диагноз):\n");
            int n = 1;
            for (String f : findings) out.append(n++).append(". ").append(f).append("\n");
        } else {
            out.append("\nПо доступному снимку нет достаточных взаимосвязанных признаков, чтобы выделить конкретную причину. ");
            out.append("Это не означает, что автомобиль исправен: для перемежающихся симптомов нужны данные в момент проявления неисправности и несколько последовательных замеров.\n");
        }

        out.append("\nЧЕГО НЕ ХВАТАЕТ ДЛЯ БОЛЕЕ ТОЧНОГО ВЫВОДА:\n");
        if (!s.pid.containsKey("0C")) out.append("• стабильных оборотов двигателя (010C);\n");
        if (!s.pid.containsKey("05")) out.append("• температуры ОЖ (0105);\n");
        if (!s.pid.containsKey("42")) out.append("• напряжения ЭБУ (0142);\n");
        if (!s.pid.containsKey("06") || !s.pid.containsKey("07")) out.append("• топливных коррекций (0106/0107), если этот ЭБУ их поддерживает;\n");
        if (!s.pid.containsKey("03") && s.dtc.isEmpty()) out.append("• подтверждённого ответа на чтение сохранённых DTC (03);\n");
        out.append("• повторных замеров и данных именно в момент симптома;\n");
        out.append("• фирменных параметров конкретного контроллера. Стандартный OBD-II может их не предоставлять.\n");
        out.append("\\nЧТО ПРОВЕРИТЬ НА МАШИНЕ — ПЛАН ПО ПРИОРИТЕТУ\\n");
        out.append("План сформирован автоматически из кодов и измеренных PID. Сначала простые проверки; детали не менять без подтверждения.\\n");
        if (s.dtc.contains("P0507")) {
            out.append("1) На заглушённом моторе проверить, полностью ли возвращается дроссель/трос и не заедает ли заслонка; осмотреть патрубок после MAF, вакуумные шланги и уплотнения на трещины или слетевшие соединения. Подсос подтвердить дымогенератором; не распылять горючие жидкости на работающий двигатель.\\n");
            out.append("2) На прогретом моторе записать 20–30 секунд RPM, TPS, MAF/MAP и STFT/LTFT на холостом ходу; затем повторить при удержании около 2000 об/мин. Если коррекция заметно положительнее на холостом и уменьшается при 2000 об/мин — это поддерживает гипотезу подсоса воздуха, но не доказывает её.\\n");
            out.append("3) Проверить дроссельный узел и канал холостого хода; регулятор ХХ проверять только если он действительно установлен на этой версии двигателя. Адаптацию выполнять по процедуре конкретного ЭБУ.\\n");
            out.append("4) Сохранить стоп-кадр P0507 и условия появления. После проверки можно очистить код и повторить запуск/прогрев, чтобы отличить текущую неисправность от старой записи.\\n");
        }
        if (hasDtcPrefix(s, "P030")) {
            out.append("Проверка пропусков: отметить цилиндр по коду; осмотреть свечи и разъёмы зажигания, проверить катушку/модуль и форсунку измерениями или перестановочным тестом по безопасной процедуре; при отсутствии электрической причины измерить компрессию.\\n");
        }
        if (s.dtc.contains("P0335") || s.dtc.contains("P0336")) {
            out.append("Проверка ДПКВ: осмотреть разъём и жгут на натяжение, масло, окисление и повреждение; проверить крепление/зазор и задающий диск. Подтверждение сигнала — осциллографом; не покупать датчик только по коду.\\n");
        }
        if (s.dtc.contains("P0171") || s.dtc.contains("P0172")) {
            out.append("Проверка смеси: сравнить STFT/LTFT на холостом и при 2000 об/мин в замкнутом контуре; проверить герметичность впуска, давление топлива и правдоподобие MAF/MAP.\\n");
        }
        if (s.dtc.isEmpty()) {
            out.append("Кодов нет: повторить запись данных в момент симптома; искать повторяющиеся скачки RPM/TPS/MAF/температуры/напряжения, а не считать отдельный NO DATA неисправностью.\\n");
        }
        out.append("\\nАВТОМАТИЧЕСКИЕ ГИПОТЕЗЫ И ЗАКОНОМЕРНОСТИ (предварительно):\\n");
        if (s.dtc.contains("P0507") && rpm != null && rpm[0] < 1200) {
            out.append("• P0507 присутствует, но текущие обороты ").append(fmt(rpm[0])).append(" об/мин не выглядят сами по себе явно высокими. Возможен сохранённый код после эпизода; нужен стоп-кадр/повторная проверка и динамический журнал.\\n");
        }
        if (s.dtc.contains("P0507") && tps != null && tps[0] > 15) {
            out.append("• TPS ").append(fmt(tps[0])).append("% — PID расчётного положения, не физический угол заслонки. Одно число не доказывает открытие заслонки; смотреть изменение TPS и фактических RPM вместе.\\n");
        }
        if (st != null && lt != null && Math.abs(st[0]+lt[0]) < 5) {
            out.append("• Суммарные топливные коррекции близки к нулю в этом снимке; явное постоянное смещение смеси не видно, но замкнутый контур и момент симптома должны быть подтверждены.\\n");
        }
        out.append("• Уровень уверенности: код задаёт направление; гипотеза сильнее, если независимые параметры меняются согласованно и проверка на машине подтверждает её.\\n");
        out.append("• Если симптом появляется только при нажатии газа/в движении, нужен журнал поездки с данными до, во время и после события; снимок на холостом ходу не локализует причину.\\n");

        out.append("\nОценка достоверности: ");
        if (!s.dtc.isEmpty() && !findings.isEmpty()) out.append("есть коды и дополнительные признаки — направление проверки обосновано, но деталь не подтверждена.");
        else if (!s.dtc.isEmpty()) out.append("есть коды DTC, но без независимых подтверждающих параметров.");
        else if (!findings.isEmpty()) out.append("есть отдельные отклонения параметров; требуется повторная проверка.");
        else out.append("низкая: данных недостаточно для локализации причины.");
        out.append("\n");
        return out.toString();
    }

    private static Snapshot parse(String raw) {
        Snapshot s = new Snapshot();
        for (String line : raw.split("\\r?\\n")) {
            String[] p = line.split("->", 2);
            if (p.length != 2) continue;
            String cmd = p[0].trim().toUpperCase(Locale.US);
            String h = p[1].replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);
            if (cmd.matches("01[0-9A-F]{2}")) {
                String pid = cmd.substring(2);
                String marker = "41" + pid;
                int at = h.indexOf(marker);
                if (at < 0) continue;
                String d = h.substring(at + 4);
                try {
                    switch (pid) {
                        case "03":
                            if (d.length() >= 2) s.pid.put(pid, new double[]{Integer.parseInt(d.substring(0,2),16)});
                            break;
                        case "04": case "05": case "0B": case "0D": case "0F": case "11": case "2F": case "42":
                            if (d.length() >= 2) {
                                int a = Integer.parseInt(d.substring(0,2),16);
                                double v = a;
                                if (pid.equals("04") || pid.equals("11") || pid.equals("2F")) v = a * 100.0 / 255.0;
                                if (pid.equals("05") || pid.equals("0F")) v = a - 40;
                                if (pid.equals("42") && d.length() >= 4) v = Integer.parseInt(d.substring(0,4),16) / 1000.0;
                                s.pid.put(pid, new double[]{v});
                            }
                            break;
                        case "06": case "07":
                            if (d.length() >= 2) s.pid.put(pid, new double[]{(Integer.parseInt(d.substring(0,2),16)-128)*100.0/128.0});
                            break;
                        case "0C":
                            if (d.length() >= 4) s.pid.put(pid, new double[]{Integer.parseInt(d.substring(0,4),16)/4.0});
                            break;
                        case "10":
                            if (d.length() >= 4) s.pid.put(pid, new double[]{Integer.parseInt(d.substring(0,4),16)/100.0});
                            break;
                        default: break;
                    }
                } catch (Exception ignored) {}
            }
            String prefix = cmd.equals("03") ? "43" : (cmd.equals("07") ? "47" : (cmd.equals("0A") ? "4A" : ""));
            if (!prefix.isEmpty()) {
                int at = h.indexOf(prefix);
                if (at >= 0) {
                    String d = h.substring(at + 2);
                    for (int i=0; i+4<=d.length(); i+=4) {
                        String code = d.substring(i,i+4);
                        if (!code.equals("0000")) s.dtc.add(formatDtc(code));
                    }
                }
            }
        }
        return s;
    }

    private static boolean hasDtcPrefix(Snapshot s, String prefix) {\n        for (String code : s.dtc) if (code.startsWith(prefix)) return true;\n        return false;\n    }\n\n    private static void addDtcCorrelations(Snapshot s, List<String> findings) {
        for (String code : s.dtc) {
            if (code.startsWith("P030")) findings.add("Зафиксирован " + code + " (пропуски воспламенения). Сопоставить цилиндр и момент появления; проверить свечу, катушку/модуль, высоковольтную часть (если установлена), форсунку и компрессию перестановочными/измерительными тестами. Не менять всё подряд.");
            else if (code.equals("P0335") || code.equals("P0336")) findings.add("Код " + code + " указывает на цепь/сигнал ДПКВ. Проверить разъём, жгут, питание/массу по схеме, крепление и задающий диск; датчик проверять осциллографом. Код не доказывает, что неисправен сам датчик.");
            else if (code.equals("P0171") || code.equals("P0172")) findings.add("Код " + code + " подтверждает отклонение состава смеси. Проверить коррекции, герметичность впуска, давление топлива, форсунки и достоверность датчиков воздуха.");
            else if (code.startsWith("P010")) findings.add("Код " + code + " относится к измерению воздуха/давлению во впуске. Проверить разъём, питание, массу, проводку, герметичность впуска и правдоподобность показаний; не считать датчик автоматически неисправным.");
            else if (code.startsWith("P011")) findings.add("Код " + code + " относится к температурному сигналу. На холодном моторе сравнить показание с окружающей температурой, проверить разъём, проводку и цепь датчика.");
            else if (code.startsWith("P012")) findings.add("Код " + code + " относится к сигналу дросселя. Проверить опорное питание, массу, проводку и плавность сигнала по всему ходу заслонки.");
            else if (code.startsWith("P035")) findings.add("Код " + code + " относится к первичной/управляющей цепи зажигания. Проверить питание, разъёмы, проводку и управляющий сигнал; катушку подтверждать измерением.");
            else if (code.startsWith("P020")) findings.add("Код " + code + " относится к цепи форсунки. Проверить разъём, проводку, питание и управляющий импульс; код не доказывает механическую неисправность форсунки.");
            else if (code.equals("P0507")) findings.add("P0507: ЭБУ зарегистрировал обороты холостого хода выше ожидаемых. Сопоставить стоп-кадр и фактические обороты; проверить подсос воздуха, дроссельный узел, привод/регулятор холостого хода (если установлен), трос/механизм заслонки и адаптацию по документации конкретного ЭБУ. Сам код не доказывает неисправность РХХ.");
            else if (code.startsWith("P050")) findings.add("Код " + code + " относится к холостому ходу/скорости. Проверить соответствующую цепь, подсос воздуха, дроссель и фактические условия появления кода.");
        }
    }

    private static String formatDtc(String x) {
        int a = Integer.parseInt(x.substring(0,1),16);
        char[] prefix = {'P','C','B','U'};
        int n = ((a & 3) << 2) | Integer.parseInt(x.substring(1,2),16);
        return "" + prefix[a >> 2] + String.format(Locale.US, "%02d", n) + x.substring(2);
    }
    private static String dtcMeaning(String c) {
        if (c.matches("P030[0-4]")) return "пропуски воспламенения";
        if (c.equals("P0335") || c.equals("P0336")) return "цепь/сигнал датчика положения коленвала";
        if (c.equals("P0171")) return "бедная смесь";
        if (c.equals("P0172")) return "богатая смесь";
        if (c.startsWith("P010")) return "система измерения воздуха/давления во впуске";
        if (c.startsWith("P011")) return "температурный сигнал";
        if (c.startsWith("P012")) return "сигнал положения дросселя";
        if (c.startsWith("P035")) return "электрическая цепь зажигания";
        if (c.startsWith("P020")) return "электрическая цепь форсунки";
        if (c.equals("P0507")) return "обороты холостого хода выше ожидаемых";
        if (c.startsWith("P050")) return "холостой ход или сигнал скорости";
        return "код OBD-II; точное описание зависит от контроллера";
    }
    private static String dtcCheck(String c) {
        if (c.startsWith("P030")) return "Сохранить стоп-кадр и проверить соответствующий цилиндр.";
        if (c.equals("P0335") || c.equals("P0336")) return "Проверить разъём/проводку и форму сигнала ДПКВ.";
        return "Проверить цепь, стоп-кадр и сопутствующие параметры по документации ЭБУ.";
    }
    private static String fmt(double v) { return String.format(Locale.US, "%.1f", v); }
}
