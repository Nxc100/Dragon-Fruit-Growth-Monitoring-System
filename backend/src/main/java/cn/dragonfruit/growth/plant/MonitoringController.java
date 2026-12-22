package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Reply;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
public class MonitoringController {
    private static final String KEY="Idempotency-Key";
    private final Observations observations;
    private final Alerts alerts;
    private final Records records;
    private final Dashboard dashboard;
    private final Interpretations interpretations;
    private final ObservationTrends trends;

    public MonitoringController(Observations observations,Alerts alerts,Records records,Dashboard dashboard,Interpretations interpretations, ObservationTrends trends) {
        this.observations=observations;
        this.alerts=alerts;
        this.records=records;
        this.dashboard=dashboard;
        this.interpretations=interpretations;
        this.trends=trends;
    }

    @GetMapping("/monitoring/batches/{id}/observations")
    public Reply history(@AuthenticationPrincipal Actor actor,@PathVariable long id,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,
                         @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                         @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate,
                         @RequestParam(required=false) String source,@RequestParam(required=false) String state) {
        return Reply.ok(observations.history(actor,id,new Page(page,pageSize),startDate,endDate,source,state));
    }

    @GetMapping("/monitoring/observations/{id}")
    public Reply observation(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(observations.detail(actor,id)); }

    @GetMapping("/monitoring/batches/{id}/latest-observation")
    public Reply latest(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(observations.latest(actor,id)); }

    @GetMapping("/monitoring/batches/{id}/observation-context")
    public Reply context(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(observations.context(actor,id)); }

    @GetMapping("/monitoring/batches/{id}/trend")
    public Reply trend(@AuthenticationPrincipal Actor actor,@PathVariable long id,@RequestParam String metricCode,@RequestParam(defaultValue="DAY") String window,
                       @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate date) {
        return Reply.ok(trends.internal(actor,id,Metric.read(metricCode),window,date==null?GrowthTime.today():date));
    }

    @PostMapping("/technician/batches/{id}/observations") @ResponseStatus(HttpStatus.CREATED)
    public Reply sample(@AuthenticationPrincipal Actor actor,@PathVariable long id,@Valid @RequestBody PlantInput.Sample body,@RequestHeader(KEY) String key) {
        return Reply.ok(observations.create(actor,id,body,key));
    }

    @PostMapping("/technician/observations/{id}/correct")
    public Reply correct(@AuthenticationPrincipal Actor actor,@PathVariable long id,@Valid @RequestBody PlantInput.Correction body,@RequestHeader(KEY) String key) {
        return Reply.ok(observations.correct(actor,id,body,key));
    }

    @PostMapping("/technician/observations/{id}/interpretation")
    public Reply interpretation(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(interpretations.explain(actor,id)); }

    @GetMapping("/monitoring/alerts")
    public Reply alerts(@AuthenticationPrincipal Actor actor,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,
                        @RequestParam(required=false) Long plotId,@RequestParam(required=false) Long batchId,@RequestParam(required=false) Long assigneeId,
                        @RequestParam(required=false) String stageCode,@RequestParam(required=false) String metricCode,@RequestParam(required=false) String status,
                        @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                        @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate,
                        @RequestParam(required=false) String dateBasis) {
        return Reply.ok(alerts.list(actor,new Page(page,pageSize),plotId,batchId,assigneeId,stageCode,metricCode,status,startDate,endDate,dateBasis));
    }

    @GetMapping("/monitoring/alerts/{id}")
    public Reply alert(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(alerts.detail(actor,id)); }

    @PostMapping("/technician/alerts/{id}/{action}")
    public Reply act(@AuthenticationPrincipal Actor actor,@PathVariable long id,@PathVariable String action,
                     @Valid @RequestBody PlantInput.AlertAction body,@RequestHeader(KEY) String key) {
        return Reply.ok(alerts.act(actor,id,action,body,key));
    }

    @GetMapping("/technician/messages")
    public Reply messages(@AuthenticationPrincipal Actor actor,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,
                          @RequestParam(required=false) Boolean unread) { return Reply.ok(alerts.messages(actor,new Page(page,pageSize),unread)); }

    @GetMapping("/technician/messages/unread-count")
    public Reply unread(@AuthenticationPrincipal Actor actor) { return Reply.ok(alerts.unread(actor)); }

    @PostMapping("/technician/messages/mark-read")
    public Reply read(@AuthenticationPrincipal Actor actor,@RequestBody MarkRead body) { return Reply.ok(alerts.markRead(actor,body.ids())); }

    @GetMapping("/growth-records")
    public Reply records(@AuthenticationPrincipal Actor actor,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,
                          @RequestParam(required=false) Long plotId,@RequestParam(required=false) Long batchId,
                          @RequestParam(required=false) String stageCode,@RequestParam(required=false) String kind,
                          @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                          @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate,
                          @RequestParam(required=false) Boolean effectiveOnly) {
        return Reply.ok(records.list(actor,new Page(page,pageSize),plotId,batchId,stageCode,kind,startDate,endDate,effectiveOnly));
    }

    @GetMapping("/growth-records/{id}")
    public Reply record(@AuthenticationPrincipal Actor actor,@PathVariable long id) { return Reply.ok(records.detail(actor,id)); }

    @PostMapping("/growth-records/farm-activities") @ResponseStatus(HttpStatus.CREATED)
    public Reply farm(@AuthenticationPrincipal Actor actor,@Valid @RequestBody Records.Farm body,@RequestHeader(KEY) String key) {
        return Reply.ok(records.farm(actor,body,key));
    }

    @PostMapping("/growth-records/harvests") @ResponseStatus(HttpStatus.CREATED)
    public Reply harvest(@AuthenticationPrincipal Actor actor,@Valid @RequestBody Records.Harvest body,@RequestHeader(KEY) String key) {
        return Reply.ok(records.harvest(actor,body,key));
    }

    @PostMapping("/growth-records/{id}/void")
    public Reply voidRecord(@AuthenticationPrincipal Actor actor,@PathVariable long id,@Valid @RequestBody Records.VoidRecord body,@RequestHeader(KEY) String key) {
        return Reply.ok(records.voidRecord(actor,id,body,key));
    }

    @PatchMapping("/growth-records/{id}/farm")
    public Reply editFarm(@AuthenticationPrincipal Actor actor,@PathVariable long id,@Valid @RequestBody Records.FarmEdit body,
                          @RequestHeader(KEY) String key) {
        return Reply.ok(records.editFarm(actor,id,body,key));
    }

    @GetMapping("/monitoring/dashboard")
    public Reply dashboard(@AuthenticationPrincipal Actor actor,@RequestParam(required=false) Long plotId,
                           @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                           @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Reply.ok(dashboard.data(actor,plotId,startDate,endDate));
    }

    public record MarkRead(List<Long> ids) {}
}
