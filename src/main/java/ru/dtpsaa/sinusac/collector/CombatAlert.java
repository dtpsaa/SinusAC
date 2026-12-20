package ru.dtpsaa.sinusac.collector;

import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.Function;

/** Presentation only. VL here counts strong windows in this fight, not punishment points. */
final class CombatAlert {
    private static final int CAPACITY = 12;

    private CombatAlert() {}

    static String render(String player, JsonObject data, Function<String, String> text) {
        double index = number(data, "series");
        double high = number(data, "high");
        double recent = number(data, "recent");
        boolean validCount = recent >= 1 && recent <= CAPACITY && recent == Math.rint(recent)
                && high >= 0 && high <= recent && high == Math.rint(high);
        boolean ready = validCount && recent >= 3 && index >= 0 && index <= 1;
        String band = !ready ? "pending" : index >= .80 ? "high" : index >= .50 ? "medium" : "low";
        String score = text.apply("assessment." + band)
                .replace("{percent}", ready ? percent(index) : "—");
        boolean review = ready && "review".equals(data.get("state").getAsString());
        var split = data.has("specialists97") && data.get("specialists97").isJsonObject()
                ? data.getAsJsonObject("specialists97") : null;
        if (split != null) {
            String ka=typeScore(split,"killaura",ready,text);
            String aa=typeScore(split,"aimassist",ready,text);
            return text.apply("assessment.split97").replace("{player}",player)
                .replace("{ka}",ka).replace("{aa}",aa)
                .replace("{vl}",validCount ? Integer.toString((int)high) : "—")
                .replace("{limit}",Integer.toString(CAPACITY))
                .replace("{marker}",review ? text.apply("assessment.marker") : "");
        }
        return text.apply("assessment.compact")
                .replace("{player}", player)
                .replace("{score}", score)
                .replace("{vl}", validCount ? Integer.toString((int) high) : "—")
                .replace("{limit}", Integer.toString(CAPACITY))
                .replace("{marker}", review ? text.apply("assessment.marker") : "");
    }

    private static String typeScore(JsonObject head,String key,boolean ready,Function<String,String> text) {
        double value=number(head,key);
        if (!ready || !(value>=0 && value<=1)) return text.apply("assessment.pending");
        String band=value>=.8 ? "high" : value>=.5 ? "medium" : "low";
        return text.apply("assessment."+band).replace("{percent}",percent(value));
    }

    private static double number(JsonObject data, String key) {
        var value = data.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            return Double.NaN;
        return value.getAsDouble();
    }

    private static String percent(double value) {
        if (value <= 0 || value >= .001) return String.format(Locale.ROOT, "%.1f%%", value * 100);
        BigDecimal percent = BigDecimal.valueOf(value).movePointRight(2).setScale(4, RoundingMode.HALF_UP);
        return percent.signum() == 0 ? "<0.0001%" : percent.stripTrailingZeros().toPlainString() + "%";
    }
}
