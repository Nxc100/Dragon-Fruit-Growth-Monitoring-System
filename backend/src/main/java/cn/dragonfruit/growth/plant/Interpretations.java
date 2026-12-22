package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class Interpretations {
    private final Observations observations;
    private final RestTemplate client;
    private final String endpoint;

    public Interpretations(Observations observations, @Value("${dfg.ai-base-url}") String baseUrl,
                           @Value("${DFG_AI_READ_TIMEOUT:2000}") int readTimeout) {
        this.observations=observations;
        this.endpoint=baseUrl.replaceAll("/+$", "")+"/internal/v1/observation-interpretations";
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(500);
        factory.setReadTimeout(readTimeout);
        this.client=new RestTemplate(factory);
    }

    public Object explain(Actor actor,long id) {
        var observed=observations.detail(actor,id);
        JsonNode judgments=(JsonNode) observed.get("judgments");
        JsonNode thresholds=(JsonNode) observed.get("thresholdSnapshot");
        var facts=new LinkedHashMap<String,Object>();
        for (var metric:Metric.values()) {
            String result=judgments.path(metric.name()).asText();
            if ("NORMAL".equals(result)) continue;
            String field = switch(metric) {
                case AIR_TEMPERATURE -> "airTemperature";
                case AIR_HUMIDITY -> "airHumidity";
                case SOIL_TEMPERATURE -> "soilTemperature";
                case SOIL_MOISTURE -> "soilMoisture";
                case LIGHT_INTENSITY -> "lightIntensity";
                case SOIL_PH -> "soilPh";
            };
            facts.put(metric.name(),Map.of("metricCode",metric.name(),"label",metric.label,
                    "value",observed.get(field),"unit",metric.unit,"result",result,
                    "lower",thresholds.path(metric.name()).path("lower").asText(),
                    "upper",thresholds.path(metric.name()).path("upper").asText(),"suggestion",suggestion(metric,result)));
        }
        var answer=new LinkedHashMap<String,Object>();
        answer.put("observationId",Long.toString(id));
        answer.put("observedAt",observed.get("observedAt"));
        answer.put("metrics",facts.values());
        try {
            var body=Map.of("observationId",Long.toString(id),"stageCode",observed.get("stageCode"),"facts",facts.values());
            var result=client.postForObject(endpoint,body,JsonNode.class);
            if (result!=null && result.path("observationId").asText().equals(Long.toString(id)) && result.path("summary").isTextual()) {
                String source=result.path("source").asText();
                String summary=result.path("summary").asText();
                if (("SPRING_AI_SIMULATED".equals(source)||"SPRING_AI_LIVE".equals(source))&&!summary.isBlank()&&summary.length()<=1200) {
                    answer.put("source",source);
                    answer.put("summary",summary);
                    return answer;
                }
            }
        } catch (RestClientException ignored) {
            // The persisted observation is the source of truth even when the explanation service is unavailable.
        }
        answer.put("source","LOCAL_RULES");
        answer.put("summary",facts.isEmpty()?"本次观测六项指标均在对应阶段的阈值区间内。":"本次观测有 "+facts.size()+" 项越界。请核实实测值与阈值，并登记处置和复测。");
        return answer;
    }

    private String suggestion(Metric metric,String result) {
        if ("LOW".equals(result)) return switch(metric) {
            case SOIL_MOISTURE -> "核实土壤测值后可登记模拟灌溉，再采集新观测。";
            case LIGHT_INTENSITY -> "核实遮挡后可登记模拟补光，再采集新观测。";
            default -> "核实观测并登记人工措施或继续观察。";
        };
        return switch(metric) {
            case AIR_HUMIDITY,AIR_TEMPERATURE -> "核实棚内情况后可登记模拟通风，并安排复测。";
            default -> "核实观测并登记人工措施或继续观察。";
        };
    }
}
