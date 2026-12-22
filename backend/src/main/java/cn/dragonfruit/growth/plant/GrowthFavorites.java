package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class GrowthFavorites {
    private final Store store;

    public GrowthFavorites(Store store) {
        this.store = store;
    }

    public Page.Result list(Actor actor, Page page) {
        long total = store.count("SELECT COUNT(*) FROM growth_favorite WHERE user_id=? AND removed_at IS NULL", actor.id());
        return page.result(store.views(store.rows("""
                SELECT f.batch_id,f.note,f.updated_at,g.plot_name,g.cultivar_name,g.stage_code,g.growth_status
                FROM growth_favorite f LEFT JOIN v_public_growth g ON g.batch_id=f.batch_id
                WHERE f.user_id=? AND f.removed_at IS NULL
                ORDER BY f.updated_at DESC,f.batch_id DESC LIMIT ? OFFSET ?
                """, actor.id(), page.pageSize(), page.offset())), total);
    }

    public boolean contains(Actor actor, long id) {
        return store.count("SELECT COUNT(*) FROM growth_favorite WHERE user_id=? AND batch_id=? AND removed_at IS NULL",
                actor.id(), id) != 0;
    }

    @Transactional
    public Map<String, Object> add(Actor actor, long id) {
        store.require("公开批次", "SELECT batch_id FROM v_public_growth WHERE batch_id=?", id);
        store.update("""
                INSERT INTO growth_favorite(user_id,batch_id) VALUES(?,?)
                ON DUPLICATE KEY UPDATE updated_at=IF(removed_at IS NULL,updated_at,UTC_TIMESTAMP(6)),
                  note=IF(removed_at IS NULL,note,''), removed_at=NULL
                """, actor.id(), id);
        return detail(actor, id);
    }

    @Transactional
    public Map<String, Object> edit(Actor actor, long id, String note) {
        if (note == null || note.length() > 300) throw Problem.invalid("收藏备注最多 300 字");
        store.require("收藏", "SELECT batch_id FROM growth_favorite WHERE user_id=? AND batch_id=? AND removed_at IS NULL FOR UPDATE", actor.id(), id);
        store.update("UPDATE growth_favorite SET note=?,updated_at=UTC_TIMESTAMP(6) WHERE user_id=? AND batch_id=?", note.strip(), actor.id(), id);
        return detail(actor, id);
    }

    public void remove(Actor actor, long id) {
        store.update("UPDATE growth_favorite SET removed_at=UTC_TIMESTAMP(6) WHERE user_id=? AND batch_id=? AND removed_at IS NULL", actor.id(), id);
    }

    private Map<String, Object> detail(Actor actor, long id) {
        return store.view(store.require("收藏", """
                SELECT f.batch_id,f.note,f.updated_at,g.plot_name,g.cultivar_name,g.stage_code,g.growth_status
                FROM growth_favorite f LEFT JOIN v_public_growth g ON g.batch_id=f.batch_id
                WHERE f.user_id=? AND f.batch_id=? AND f.removed_at IS NULL
                """, actor.id(), id));
    }
}
