package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class GrowthAssistant {
    private static final Page RESULTS = new Page(1, 6);
    private static final String ID = "\\s*#?\\s*([1-9][0-9]{0,18})";
    private static final String VALUE = "\\s*[：:]\\s*(.+)";
    private static final Pattern CREATE_CULTIVAR = Pattern.compile("^(?:新增|添加|创建)品种\\s*[：:]?\\s*(.{1,80})$");
    private static final Pattern EDIT_CULTIVAR = Pattern.compile("^(?:修改|更新)品种" + ID + "(?:\\s*(?:简介|说明|描述))?" + VALUE + "$");
    private static final Pattern DISABLE_CULTIVAR = Pattern.compile("^(?:停用|删除)品种" + ID + "$");
    private static final Pattern FARM_CREATE = Pattern.compile("^(?:登记|新增|添加|记录)(?:巡查|农事)(?:记录)?\\s*[，,]?\\s*批次" + ID + VALUE + "$");
    private static final Pattern FARM_EDIT = Pattern.compile("^(?:修改|更新)(?:巡查|农事)(?:记录)?" + ID + VALUE + "$");
    private static final Pattern FARM_VOID = Pattern.compile("^(?:作废|删除)(?:巡查|农事)(?:记录)?" + ID + VALUE + "$");
    private static final Pattern STAR_ADD = Pattern.compile("^(?:收藏|关注)(?:公开)?批次" + ID + "$");
    private static final Pattern STAR_EDIT = Pattern.compile("^(?:修改|更新|设置)收藏(?:批次)?" + ID + "(?:\\s*备注)?" + VALUE + "$");
    private static final Pattern STAR_REMOVE = Pattern.compile("^(?:取消收藏|删除收藏|取消关注)(?:批次)?" + ID + "$");
    private static final Pattern EXPLAIN = Pattern.compile("^(?:解读|分析)观测" + ID + "$");
    private static final Pattern PUBLIC_SEARCH = Pattern.compile("^(?:查询|查看|搜索|看看)(?:公开批次|公开地块)(?:\\s*[：:]\\s*(.+))?$");

    private final Cultivars cultivars;
    private final Alerts alerts;
    private final Records records;
    private final GrowthFavorites favorites;
    private final PublicGrowth publicGrowth;
    private final Dashboard dashboard;
    private final PlantAccess access;
    private final Interpretations interpretations;
    private final Audit audit;

    public GrowthAssistant(Cultivars cultivars, Alerts alerts, Records records, GrowthFavorites favorites,
                           PublicGrowth publicGrowth, Dashboard dashboard, PlantAccess access,
                           Interpretations interpretations, Audit audit) {
        this.cultivars = cultivars;
        this.alerts = alerts;
        this.records = records;
        this.favorites = favorites;
        this.publicGrowth = publicGrowth;
        this.dashboard = dashboard;
        this.access = access;
        this.interpretations = interpretations;
        this.audit = audit;
    }

    public record Message(@NotBlank @Size(max = 1050) String text, Long expectedVersion,
                          @Size(max = 4) List<@NotNull @Valid Exchange> history) {}
    public record Exchange(@NotBlank @Size(max = 1050) String question,
                           @NotBlank @Size(max = 1500) String reply) {}
    public record Item(String title, String detail, String path) {}
    public record Answer(String status, String text, List<Item> items, String change, Long expectedVersion, String suggestion) {
        static Answer of(String status, String text, List<Item> items, String change) {
            return new Answer(status, text, items, change, null, null);
        }

        static Answer confirm(String text, long version) {
            return new Answer("CONFIRM", text, List.of(), null, version, null);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Answer ask(Actor actor, Message input, String key) {
        String text = input.text().strip().replaceAll("^(?:请帮我|请|帮我)", "").strip();
        if (!text.contains("：") && !text.contains(":")) text = text.replaceAll("[。？?！!]+$", "").strip();
        var publicSearch = PUBLIC_SEARCH.matcher(text);
        if (publicSearch.matches()) return published(publicSearch.group(1));
        return switch (actor.role()) {
            case "ADMIN" -> admin(actor, input, key, text);
            case "TECHNICIAN" -> technician(actor, input, key, text);
            case "USER" -> observer(actor, input, key, text);
            default -> throw new Problem(403, "FORBIDDEN", "当前角色无法使用助手", null);
        };
    }

    private Answer admin(Actor actor, Message input, String key, String text) {
        var create = CREATE_CULTIVAR.matcher(text);
        var edit = EDIT_CULTIVAR.matcher(text);
        var disable = DISABLE_CULTIVAR.matcher(text);
        if (create.matches()) {
            var command = new PlantInput.Cultivar(required(create.group(1), 80), null, null, null);
            audit.once(actor, "ASSISTANT_CREATE_CULTIVAR", "SYSTEM", 0, null, key, command, () -> cultivars.create(actor, command));
            return done("已新增品种「" + command.name() + "」。可以在品种管理中配置阶段阈值。", "品种与阈值", "/admin/cultivars", "cultivars");
        }
        if (edit.matches()) {
            long id = id(edit.group(1));
            String description = required(edit.group(2), 1000);
            audit.once(actor, "ASSISTANT_EDIT_CULTIVAR", "CULTIVAR", id, null, key, description, () -> {
                var row = cultivars.detail(id);
                return cultivars.edit(actor, id, new PlantInput.Cultivar(label(row, "name"), description,
                        label(row, "pestNotes"), version(row)));
            });
            return done("已更新品种 #" + id + " 的简介。", "品种与阈值", "/admin/cultivars", "cultivars");
        }
        if (disable.matches()) {
            long id = id(disable.group(1));
            if (input.expectedVersion() == null) {
                var row = cultivars.detail(id);
                return Answer.confirm("停用「" + label(row, "name") + "」后，无法使用该品种新开批次。", version(row));
            }
            cultivars.status(actor, id, new PlantInput.Status(false, input.expectedVersion()), key);
            return done("已停用品种 #" + id + "。", "品种与阈值", "/admin/cultivars", "cultivars");
        }
        if (text.matches("^(?:查询|查看|列出|有哪些)品种(?:列表)?$")) {
            var list = cultivars.list(RESULTS, null, null);
            return list(list, "个品种", "/admin/cultivars", "id", "name", "description");
        }
        return monitoring(actor, text, "试试「查看待办预警」「生成监测简报」或「查询品种」。也可以输入「新增品种 你的品种名」「修改品种 1：新的品种简介」「停用品种 1」。");
    }

    private Answer technician(Actor actor, Message input, String key, String text) {
        var add = FARM_CREATE.matcher(text);
        var edit = FARM_EDIT.matcher(text);
        var remove = FARM_VOID.matcher(text);
        var explain = EXPLAIN.matcher(text);
        if (add.matches()) {
            long batch = id(add.group(1));
            String description = required(add.group(2), 1000);
            var row = audit.once(actor, "ASSISTANT_CREATE_INSPECTION", "BATCH", batch, null, key, description, () -> {
                access.batch(actor, batch);
                long stage = Store.number(access.stage(batch).get("id"));
                var command = new Records.Farm(batch, stage, "INSPECT", GrowthTime.now().atOffset(ZoneOffset.UTC).toString(),
                        description, null, null, null);
                return records.farm(actor, command, key);
            });
            String id = storeResultId(row);
            return done("已登记批次 #" + batch + " 的巡查记录 #" + id + "。", "生长档案", "/technician/records", "records");
        }
        if (edit.matches()) {
            long id = id(edit.group(1));
            String description = required(edit.group(2), 1000);
            audit.once(actor, "ASSISTANT_EDIT_INSPECTION", "GROWTH_RECORD", id, null, key, description, () -> {
                var row = records.detail(actor, id);
                return records.editFarm(actor, id, new Records.FarmEdit(version(row), description), key);
            });
            return done("已更新农事记录 #" + id + "。", "生长档案", "/technician/records", "records");
        }
        if (remove.matches()) {
            long id = id(remove.group(1));
            String reason = required(remove.group(2), 500);
            if (input.expectedVersion() == null) {
                var row = records.detail(actor, id);
                if (!Long.toString(actor.id()).equals(label(row, "createdBy"))) throw Problem.missing("生长档案");
                if (!"FARM".equals(row.get("recordKind")) || row.get("voidedAt") != null) throw Problem.conflict("请选择有效农事记录");
                return Answer.confirm("作废农事记录 #" + id + "「" + label(row, "description") + "」。原因：" + reason, version(row));
            }
            if (!"FARM".equals(records.detail(actor, id).get("recordKind"))) throw Problem.invalid("此指令仅可作废农事记录");
            records.voidRecord(actor, id, new Records.VoidRecord(input.expectedVersion(), reason), key);
            return done("已作废农事记录 #" + id + "，原记录保留在生长档案。", "生长档案", "/technician/records", "records");
        }
        if (explain.matches()) {
            var result = interpretations.explain(actor, id(explain.group(1)));
            if (result instanceof Map<?, ?> row) return Answer.of("ANSWER", row.get("summary").toString(), List.of(), null);
        }
        if (text.matches("^(?:查询|查看|列出)(?:我的)?(?:农事记录|生长档案|巡查记录)$")) {
            var list = records.list(actor, RESULTS, null, null, null, "FARM", null, null, null);
            return list(list, "条农事记录", "/technician/records", "id", "plotName", "description");
        }
        return monitoring(actor, text, "试试「查看待办预警」「生成监测简报」或「查询农事记录」。登记巡查可输入「登记巡查 批次 101：检查支架和根区」。");
    }

    private Answer observer(Actor actor, Message input, String key, String text) {
        var add = STAR_ADD.matcher(text);
        var edit = STAR_EDIT.matcher(text);
        var remove = STAR_REMOVE.matcher(text);
        if (add.matches()) {
            var row = favorites.add(actor, id(add.group(1)));
            return done("已收藏「" + label(row, "plotName") + "」。", "我的收藏", "/growth/favorites", "favorites");
        }
        if (edit.matches()) {
            favorites.edit(actor, id(edit.group(1)), required(edit.group(2), 300));
            return done("已保存批次 #" + edit.group(1) + " 的收藏备注。", "我的收藏", "/growth/favorites", "favorites");
        }
        if (remove.matches()) {
            long id = id(remove.group(1));
            favorites.remove(actor, id);
            return done("批次 #" + id + " 已从收藏移除。", "我的收藏", "/growth/favorites", "favorites");
        }
        if (text.matches("^(?:查询|查看|列出)?(?:我的收藏|收藏列表)$")) {
            return list(favorites.list(actor, RESULTS), "条收藏", "/growth/favorites", "batchId", "plotName", "note");
        }
        return Answer.of("HELP", "试试「查询公开批次」「查询公开批次：红心火龙果」「查看我的收藏」或「收藏批次 101」。", List.of(), null);
    }

    private Answer monitoring(Actor actor, String text, String help) {
        String home = actor.admin() ? "/admin" : "/technician";
        if (text.matches("^(?:(?:查询|查看|列出)?(?:我的)?(?:待办|未结|待处理)?预警)$")) {
            var result = alerts.list(actor, RESULTS, null, null, null, null, null, "OPEN", null, null, null);
            var items = result.items().stream().map(item -> {
                var row = (Map<?, ?>) item;
                return new Item(label(row, "plotName") + " · 预警 #" + label(row, "id"),
                        Metric.read(label(row, "metricCode")).label, home + "/alerts/" + label(row, "id"));
            }).toList();
            return Answer.of("ANSWER", "当前有 " + result.total() + " 条未结预警。", items, null);
        }
        if (text.matches("^(?:生成|查看|查询)?(?:近七天|今日|本周)?(?:监测简报|监测概况|监测看板)$")) {
            var today = GrowthTime.today();
            var start = text.contains("今日") ? today : text.contains("本周") ? today.minusDays(today.getDayOfWeek().getValue() - 1) : today.minusDays(6);
            var data = dashboard.data(actor, null, start, today);
            return Answer.of("ANSWER", start + " 至 " + today + "，监测范围内有 " + ((List<?>) data.get("current")).size()
                    + " 个在种批次，" + data.get("pendingCollection") + " 个待采集，" + data.get("openCount")
                    + " 条未结预警。统计期内采收 " + data.get("harvestKg") + " kg。",
                    List.of(new Item("打开监测看板", "", home + "/dashboard")), null);
        }
        return Answer.of("HELP", help, List.of(), null);
    }

    private Answer published(String keyword) {
        var batches = publicGrowth.list(RESULTS, null, null, keyword);
        var items = batches.items().stream().map(item -> {
            var row = (Map<?, ?>) item;
            String id = label(row, "batchId");
            return new Item(label(row, "plotName") + " · #" + id, label(row, "cultivarName"), "/growth/" + id);
        }).toList();
        return Answer.of("ANSWER", "找到 " + batches.total() + " 个公开批次。", items, null);
    }

    private Answer list(Page.Result result, String unit, String path, String id, String title, String description) {
        var items = result.items().stream().map(item -> {
            var row = (Map<?, ?>) item;
            String name = label(row, title);
            return new Item((name.isBlank() ? "记录" : name) + " · #" + label(row, id), label(row, description), path);
        }).toList();
        return Answer.of("ANSWER", "找到 " + result.total() + " " + unit + "。", items, null);
    }

    private Answer done(String text, String label, String path, String change) {
        return Answer.of("ANSWER", text, List.of(new Item(label, "", path)), change);
    }

    private static String label(Map<?, ?> row, String field) {
        Object value = row.get(field);
        return value == null ? "" : value.toString();
    }

    private static long version(Map<?, ?> row) {
        return Store.number(row.get("rowVersion"));
    }

    private static long id(String value) {
        try { return Long.parseLong(value); }
        catch (NumberFormatException e) { throw Problem.invalid("编号超出有效范围"); }
    }

    private static String required(String text, int limit) {
        String value = text.strip();
        if (value.isEmpty() || value.length() > limit) throw Problem.invalid("请填写 1 至 " + limit + " 字");
        return value;
    }

    private static String storeResultId(Object value) {
        if (value instanceof com.fasterxml.jackson.databind.JsonNode node) return node.path("id").asText();
        return label((Map<?, ?>) value, "id");
    }
}
