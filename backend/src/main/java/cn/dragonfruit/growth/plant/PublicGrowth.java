package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.db.Store;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Map;

@Service
public class PublicGrowth {
    private final Store store;

    public PublicGrowth(Store store) {
        this.store = store;
    }

    public Page.Result list(Page page, Long cultivarId, String stageCode, String keyword) {
        var where = new StringBuilder(" FROM v_public_growth WHERE 1=1");
        var parameters = new ArrayList<>();
        if (cultivarId != null) { where.append(" AND cultivar_id=?"); parameters.add(cultivarId); }
        if (stageCode != null && !stageCode.isBlank()) { where.append(" AND stage_code=?"); parameters.add(Stage.read(stageCode).name()); }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (LOCATE(?,cultivar_name)>0 OR LOCATE(?,plot_name)>0)");
            parameters.add(keyword.strip()); parameters.add(keyword.strip());
        }
        long total = store.count("SELECT COUNT(*)" + where, parameters.toArray());
        parameters.add(page.pageSize()); parameters.add(page.offset());
        return page.result(store.views(store.rows("SELECT *" + where + " ORDER BY updated_at DESC,batch_id DESC LIMIT ? OFFSET ?", parameters.toArray())), total);
    }

    public Object cultivars() {
        return store.views(store.rows("SELECT DISTINCT cultivar_id, cultivar_name FROM v_public_growth ORDER BY cultivar_name"));
    }

    public Map<String, Object> detail(long id) {
        return withStages(id, store.require("公开批次", "SELECT * FROM v_public_growth WHERE batch_id=?", id));
    }

    public Map<String, Object> sample(long id) {
        return store.require("公开批次", "SELECT cover_image_path,cultivar_name FROM v_public_growth WHERE batch_id=?", id);
    }

    public Map<String, Object> preview(long id) {
        var published = store.first("SELECT * FROM v_public_growth WHERE batch_id=?", id);
        if (published != null) return withStages(id, published);
        var row = store.require("种植批次", """
                SELECT b.id AS batch_id,c.id AS cultivar_id,c.name AS cultivar_name,c.description AS cultivar_description,c.cover_image_path,
                       COALESCE(p.public_name,p.name) AS plot_name,s.stage_code,s.started_at AS stage_started_at,b.public_summary,
                       CASE WHEN o.id IS NULL THEN 'PENDING_COLLECTION'
                            WHEN JSON_SEARCH(o.judgments,'one','LOW') IS NOT NULL OR JSON_SEARCH(o.judgments,'one','HIGH') IS NOT NULL
                                 OR EXISTS(SELECT 1 FROM alert a WHERE a.batch_id=b.id AND a.alert_status<>'CLOSED') THEN 'ATTENTION'
                            ELSE 'NORMAL' END AS growth_status,
                       o.observed_at AS latest_observed_at,GREATEST(b.updated_at,p.updated_at,c.updated_at,COALESCE(o.created_at,s.started_at)) AS updated_at
                FROM planting_batch b JOIN plot p ON p.id=b.plot_id JOIN cultivar c ON c.id=b.cultivar_id
                JOIN batch_stage s ON s.id=(SELECT bs.id FROM batch_stage bs WHERE bs.batch_id=b.id ORDER BY started_at DESC LIMIT 1)
                LEFT JOIN observation o ON o.id=(SELECT ob.id FROM observation ob WHERE ob.batch_id=b.id AND ob.stage_id=s.id
                                                 AND ob.observation_status='VALID' ORDER BY ob.sample_no DESC LIMIT 1)
                WHERE b.id=?
                """, id);
        return withStages(id, row);
    }

    private Map<String, Object> withStages(long id, Map<String, Object> row) {
        var view = store.view(row);
        view.put("stages", store.views(store.rows("SELECT stage_code,started_at FROM batch_stage WHERE batch_id=? ORDER BY started_at", id)));
        return view;
    }
}
