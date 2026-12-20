package ru.dtpsaa.sinusac.collector;

import com.google.gson.JsonParser;

public final class CombatAlertTest {
    private static String message(String key) {
        return switch (key) {
            case "assessment.window" -> "{player} | Window {score} | VL {vl}/{limit}{marker}";
            case "assessment.compact" -> "[SinusAI] {player} │ Подозрение {score} │ VL {vl}/{limit}{marker}";
            case "assessment.marker" -> " !";
            case "assessment.pending" -> "—";
            case "assessment.low", "assessment.medium", "assessment.high" -> key.substring(11) + " {percent}";
            default -> throw new AssertionError(key);
        };
    }

    private static void check(String state, String series, int high, int recent, String expected) {
        var data = JsonParser.parseString("{\"state\":\"" + state + "\",\"series\":" + series
                + ",\"high\":" + high + ",\"recent\":" + recent + ",\"fights\":8,\"sessions\":3}").getAsJsonObject();
        String actual = CombatAlert.render("tester", data, CombatAlertTest::message);
        if (!actual.equals("[SinusAI] tester │ Подозрение " + expected)) throw new AssertionError(actual);
    }

    public static void main(String[] args) {
        check("clear", "null", 0, 1, "— │ VL 0/12");
        check("watch", "null", 1, 2, "— │ VL 1/12");
        check("clear", "0.000041", 0, 3, "low 0.0041% │ VL 0/12");
        check("clear", "0.775", 1, 12, "medium 77.5% │ VL 1/12");
        check("watch", "0.50", 2, 6, "medium 50.0% │ VL 2/12");
        check("deep", "0.80", 4, 8, "high 80.0% │ VL 4/12");
        check("deep", "0.942", 12, 12, "high 94.2% │ VL 12/12");
        check("review", "0.921", 9, 12, "high 92.1% │ VL 9/12 !");
        check("insufficient", "null", 0, 0, "— │ VL —/12");
        check("clear", "0.33", 13, 12, "— │ VL —/12");
        var d = new com.google.gson.JsonObject();
        d.addProperty("recent", 4);
        d.addProperty("high", 0);
        d.addProperty("series", .99);
        d.addProperty("state","clear");
        d.addProperty("recent",1);
        d.addProperty("window_score",.721);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).equals("tester | Window medium 72.1% | VL 0/12"))
            throw new AssertionError("first window");
        d.addProperty("recent",2);
        d.add("series",com.google.gson.JsonNull.INSTANCE);
        d.addProperty("window_score",.088);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).contains("Window low 8.8%"))
            throw new AssertionError("second window");
        d.addProperty("recent",3);
        d.addProperty("window_score",.863);
        d.addProperty("series",.721);
        d.addProperty("high",1);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).equals("[SinusAI] tester │ Подозрение medium 72.1% │ VL 1/12"))
            throw new AssertionError("series must take priority over a single window");
        var legacy = JsonParser.parseString("{\"aimassist\":0.97,\"killaura\":0.88}");
        d.add("specialists97", legacy);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).equals("[SinusAI] tester │ Подозрение medium 72.1% │ VL 1/12"))
            throw new AssertionError("legacy fields must not change the displayed score");
        System.out.println("PASS: binary alerts, windows, VL and series");
    }
}
