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

@RestController
@RequestMapping("/api")
public class PlantController {
    private static final String KEY = "Idempotency-Key";
    private final Cultivars cultivars;
    private final Plots plots;
    private final Batches batches;
    private final PublicGrowth publicGrowth;
    private final ObservationTrends trends;

    public PlantController(Cultivars cultivars, Plots plots, Batches batches, PublicGrowth publicGrowth, ObservationTrends trends) {
        this.cultivars = cultivars;
        this.plots = plots;
        this.batches = batches;
        this.publicGrowth = publicGrowth;
        this.trends = trends;
    }

    @GetMapping("/admin/cultivars")
    public Reply cultivars(@RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize,
                           @RequestParam(required=false) String keyword, @RequestParam(required=false) Boolean enabled) {
        return Reply.ok(cultivars.list(new Page(page,pageSize),keyword,enabled));
    }

    @GetMapping("/admin/cultivars/{id}")
    public Reply cultivar(@PathVariable long id) { return Reply.ok(cultivars.detail(id)); }

    @PostMapping("/admin/cultivars") @ResponseStatus(HttpStatus.CREATED)
    public Reply newCultivar(@AuthenticationPrincipal Actor actor, @Valid @RequestBody PlantInput.Cultivar input) {
        return Reply.ok(cultivars.create(actor,input));
    }

    @PatchMapping("/admin/cultivars/{id}")
    public Reply editCultivar(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Cultivar input) {
        return Reply.ok(cultivars.edit(actor,id,input));
    }

    @PostMapping("/admin/cultivars/{id}/change-status")
    public Reply cultivarStatus(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Status input, @RequestHeader(KEY) String key) {
        return Reply.ok(cultivars.status(actor,id,input,key));
    }

    @GetMapping("/admin/cultivars/{id}/thresholds")
    public Reply thresholds(@PathVariable long id) { return Reply.ok(cultivars.thresholds(id)); }

    @PutMapping("/admin/cultivars/{id}/thresholds")
    public Reply saveThresholds(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Thresholds input, @RequestHeader(KEY) String key) {
        return Reply.ok(cultivars.saveThresholds(actor,id,input,key));
    }

    @GetMapping({"/admin/plots", "/monitoring/plots"})
    public Reply plots(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize,
                       @RequestParam(required=false) String keyword, @RequestParam(required=false) String plotType,
                       @RequestParam(required=false) Boolean enabled, @RequestParam(required=false) Long ownerId) {
        return Reply.ok(plots.list(actor,new Page(page,pageSize),keyword,plotType,enabled,ownerId));
    }

    @GetMapping("/admin/plots/{id}")
    public Reply plot(@PathVariable long id) { return Reply.ok(plots.detail(id)); }

    @PostMapping("/admin/plots") @ResponseStatus(HttpStatus.CREATED)
    public Reply newPlot(@AuthenticationPrincipal Actor actor, @Valid @RequestBody PlantInput.Plot input) {
        return Reply.ok(plots.create(actor,input));
    }

    @PatchMapping("/admin/plots/{id}")
    public Reply editPlot(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Plot input) {
        return Reply.ok(plots.edit(actor,id,input));
    }

    @PostMapping("/admin/plots/{id}/change-status")
    public Reply plotStatus(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Status input, @RequestHeader(KEY) String key) {
        return Reply.ok(plots.status(actor,id,input,key));
    }

    @PostMapping("/admin/plots/{id}/reassign")
    public Reply reassign(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.Reassign input, @RequestHeader(KEY) String key) {
        return Reply.ok(plots.reassign(actor,id,input,key));
    }

    @GetMapping({"/admin/batches", "/monitoring/batches"})
    public Reply batches(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize,
                         @RequestParam(required=false) Long plotId, @RequestParam(required=false) Long cultivarId, @RequestParam(required=false) String status,
                         @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                         @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Reply.ok(batches.list(actor,new Page(page,pageSize),plotId,cultivarId,status,startDate,endDate));
    }

    @GetMapping("/monitoring/batches/{id}")
    public Reply batch(@AuthenticationPrincipal Actor actor, @PathVariable long id) { return Reply.ok(batches.detail(actor,id)); }

    @GetMapping("/monitoring/batches/{id}/timeline")
    public Reply timeline(@AuthenticationPrincipal Actor actor, @PathVariable long id,
                          @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize,
                          @RequestParam(required=false) String kind, @RequestParam(required=false) String stageCode,
                          @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
                          @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Reply.ok(batches.timeline(actor,id,new Page(page,pageSize),kind,stageCode,startDate,endDate));
    }

    @GetMapping("/admin/batches/{id}")
    public Reply adminBatch(@AuthenticationPrincipal Actor actor, @PathVariable long id) {
        var result = batches.detail(actor,id);
        result.put("publicPreview", publicGrowth.preview(id));
        return Reply.ok(result);
    }

    @PostMapping("/admin/batches") @ResponseStatus(HttpStatus.CREATED)
    public Reply open(@AuthenticationPrincipal Actor actor, @Valid @RequestBody PlantInput.OpenBatch input, @RequestHeader(KEY) String key) {
        return Reply.ok(batches.create(actor,input,key));
    }

    @PatchMapping("/admin/batches/{id}")
    public Reply editBatch(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody PlantInput.BatchEdit input) {
        return Reply.ok(batches.edit(actor,id,input));
    }

    @PostMapping("/admin/batches/{id}/{action}")
    public Reply action(@AuthenticationPrincipal Actor actor, @PathVariable long id, @PathVariable String action,
                        @Valid @RequestBody PlantInput.BatchAction input, @RequestHeader(KEY) String key) {
        return Reply.ok(batches.action(actor,id,action,input,key));
    }

    @GetMapping("/public-growth/cultivars")
    public Reply publicCultivars() { return Reply.ok(publicGrowth.cultivars()); }

    @GetMapping("/public-growth/batches")
    public Reply publicBatches(@RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize,
                               @RequestParam(required=false) Long cultivarId, @RequestParam(required=false) String stageCode, @RequestParam(required=false) String keyword) {
        return Reply.ok(publicGrowth.list(new Page(page,pageSize),cultivarId,stageCode,keyword));
    }

    @GetMapping("/public-growth/batches/{id}")
    public Reply publicBatch(@PathVariable long id) { return Reply.ok(publicGrowth.detail(id)); }

    @GetMapping("/public-growth/batches/{id}/trend")
    public Reply publicTrend(@PathVariable long id, @RequestParam String metricCode,
                             @RequestParam(defaultValue = "DAY") String window,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Reply.ok(trends.published(id, Metric.read(metricCode), window, date == null ? GrowthTime.today() : date));
    }
}
