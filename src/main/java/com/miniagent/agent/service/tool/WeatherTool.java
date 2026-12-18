package com.miniagent.agent.service.tool;

import com.miniagent.agent.core.tool.AgentTool;
import com.miniagent.agent.core.tool.ParameterProperty;
import com.miniagent.agent.core.tool.ToolDefinition;
import com.miniagent.agent.core.tool.ToolExecutionContext;
import com.miniagent.agent.core.tool.ToolParameterSchema;
import com.miniagent.agent.core.tool.ToolResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mock weather lookup tool returning structured weather and clothing/umbrella advice.
 */
@Component
public class WeatherTool implements AgentTool {

    public record WeatherForecast(String city, String dayLabel, String condition,
                                  String tempRange, String humidity, String wind, String advice) {
    }

    private static final ToolDefinition DEFINITION = ToolDefinition.builder()
            .name("weather")
            .description("查询指定城市今天、明天或后天的天气预报与穿衣/带伞建议。")
            .parameters(ToolParameterSchema.builder()
                    .type("object")
                    .properties(new LinkedHashMap<>(Map.of(
                            "city", ParameterProperty.builder()
                                    .type("string")
                                    .description("城市名称，如 北京、上海、广州、深圳、杭州、成都、Tokyo")
                                    .build(),
                            "day", ParameterProperty.builder()
                                    .type("string")
                                    .description("查询日期：today | tomorrow | day_after_tomorrow")
                                    .enumValues(List.of("today", "tomorrow", "day_after_tomorrow"))
                                    .defaultValue("today")
                                    .build()
                    )))
                    .required(List.of("city"))
                    .build())
            .build();

    private static final Map<String, Map<String, WeatherForecast>> FORECASTS = buildForecasts();

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
        String city = String.valueOf(arguments.get("city")).trim();
        if (city.isEmpty()) {
            return ToolResult.error("weather", "EMPTY_CITY", "city 不能为空");
        }
        String day = arguments.get("day") != null ? String.valueOf(arguments.get("day")).trim() : "today";
        if (day.isEmpty()) {
            day = "today";
        }

        WeatherForecast forecast = lookup(city, day);
        String output = String.format(
                "%s（%s）天气：%s，气温 %s，湿度 %s，风力 %s。\n出行建议：%s",
                forecast.city(), forecast.dayLabel(), forecast.condition(),
                forecast.tempRange(), forecast.humidity(), forecast.wind(), forecast.advice()
        );
        String summary = String.format("%s %s %s %s，%s",
                forecast.city(), forecast.dayLabel(), forecast.condition(), forecast.tempRange(), forecast.advice());
        return ToolResult.ok("weather", output, summary);
    }

    private static WeatherForecast lookup(String city, String day) {
        String normalizedCity = city.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Map<String, WeatherForecast>> entry : FORECASTS.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(normalizedCity)) {
                return entry.getValue().getOrDefault(day, entry.getValue().get("today"));
            }
        }
        String dayLabel = switch (day) {
            case "tomorrow" -> "明天";
            case "day_after_tomorrow" -> "后天";
            default -> "今天";
        };
        return new WeatherForecast(city, dayLabel, "多云", "15°C ~ 23°C", "55%", "微风 2级", "体感舒适，建议薄外套。");
    }

    private static Map<String, Map<String, WeatherForecast>> buildForecasts() {
        Map<String, Map<String, WeatherForecast>> map = new LinkedHashMap<>();
        map.put("北京", Map.of(
                "today", new WeatherForecast("北京", "今天", "晴间多云", "14°C ~ 24°C", "40%", "北风 3级", "空气干燥，注意补水，早晚温差大。"),
                "tomorrow", new WeatherForecast("北京", "明天", "小雨转阵雨", "12°C ~ 20°C", "78%", "东北风 3-4级", "明天有阵雨，出门务必携带雨伞并穿防风外套。"),
                "day_after_tomorrow", new WeatherForecast("北京", "后天", "晴", "13°C ~ 25°C", "35%", "微风 2级", "雨过天晴，适合户外活动。")
        ));
        map.put("上海", Map.of(
                "today", new WeatherForecast("上海", "今天", "阴天", "17°C ~ 22°C", "72%", "东风 3级", "体感微凉，建议长袖衬衫加薄开衫。"),
                "tomorrow", new WeatherForecast("上海", "明天", "中雨", "16°C ~ 19°C", "88%", "东南风 4级", "降水明显，建议携带雨具并预留通勤时间。"),
                "day_after_tomorrow", new WeatherForecast("上海", "后天", "多云", "18°C ~ 24°C", "62%", "微风 2级", "天气转好。")
        ));
        map.put("广州", Map.of(
                "today", new WeatherForecast("广州", "今天", "雷阵雨", "24°C ~ 30°C", "84%", "南风 3级", "午后易有短时雷阵雨，记得带伞。"),
                "tomorrow", new WeatherForecast("广州", "明天", "多云", "25°C ~ 31°C", "75%", "东南风 2级", "闷热偏湿，建议透气短袖。")
        ));
        map.put("深圳", Map.of(
                "today", new WeatherForecast("深圳", "今天", "多云有分散阵雨", "25°C ~ 30°C", "80%", "东南风 3级", "随身备伞以防局地阵雨。"),
                "tomorrow", new WeatherForecast("深圳", "明天", "晴间多云", "25°C ~ 31°C", "70%", "微风 2级", "注意防晒补水。")
        ));
        map.put("杭州", Map.of(
                "today", new WeatherForecast("杭州", "今天", "多云", "16°C ~ 23°C", "65%", "东风 2级", "适合通勤与散步。"),
                "tomorrow", new WeatherForecast("杭州", "明天", "小雨", "15°C ~ 20°C", "82%", "东风 3级", "明日有雨，请携带雨伞。")
        ));
        map.put("成都", Map.of(
                "today", new WeatherForecast("成都", "今天", "阴天有小雨", "15°C ~ 19°C", "85%", "微风 1级", "湿凉，建议薄外套并带伞。"),
                "tomorrow", new WeatherForecast("成都", "明天", "阴转多云", "16°C ~ 22°C", "75%", "微风 2级", "早晚偏凉。")
        ));
        map.put("Tokyo", Map.of(
                "today", new WeatherForecast("Tokyo", "Today", "Sunny", "16°C ~ 22°C", "50%", "E 2级", "Pleasant weather, light jacket recommended."),
                "tomorrow", new WeatherForecast("Tokyo", "Tomorrow", "Light Rain", "14°C ~ 19°C", "79%", "NE 3级", "Bring an umbrella.")
        ));
        return map;
    }
}
