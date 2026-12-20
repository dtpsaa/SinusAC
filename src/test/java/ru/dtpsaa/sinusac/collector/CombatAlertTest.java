package ru.dtpsaa.sinusac.collector;

import com.google.gson.JsonParser;

public final class CombatAlertTest {
    private static String message(String key) {
        return switch (key) {
            case "assessment.split97" -> "KillAura {ka} | AimAssist {aa} | VL {vl}/{limit}{marker}";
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
        var fields = new com.google.gson.JsonObject();
        d.add("specialists97",fields);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).equals("KillAura — | AimAssist — | VL 0/12"))
            throw new AssertionError("pending");
        fields.addProperty("killaura", .59);
        fields.addProperty("aimassist", .98);
        if (!CombatAlert.render("tester",d,CombatAlertTest::message).equals("KillAura medium 59.0% | AimAssist high 98.0% | VL 0/12"))
            throw new AssertionError("specialist fields");
        System.out.println("PASS: legacy and dual alerts");
    }
}
