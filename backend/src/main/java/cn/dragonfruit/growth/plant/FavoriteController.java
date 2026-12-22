package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Reply;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/me/growth-favorites")
public class FavoriteController {
    private final GrowthFavorites favorites;

    public FavoriteController(GrowthFavorites favorites) {
        this.favorites = favorites;
    }

    @GetMapping
    public Reply list(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "1") int page,
                      @RequestParam(defaultValue = "20") int pageSize) {
        return Reply.ok(favorites.list(actor, new Page(page, pageSize)));
    }

    @GetMapping("/{id}")
    public Reply contains(@AuthenticationPrincipal Actor actor, @PathVariable long id) {
        return Reply.ok(Map.of("saved", favorites.contains(actor, id)));
    }

    @PutMapping("/{id}")
    public Reply add(@AuthenticationPrincipal Actor actor, @PathVariable long id) {
        return Reply.ok(favorites.add(actor, id));
    }

    @PatchMapping("/{id}")
    public Reply edit(@AuthenticationPrincipal Actor actor, @PathVariable long id, @RequestBody Note body) {
        return Reply.ok(favorites.edit(actor, id, body.note()));
    }

    @DeleteMapping("/{id}")
    public Reply remove(@AuthenticationPrincipal Actor actor, @PathVariable long id) {
        favorites.remove(actor, id);
        return Reply.ok(Map.of("batchId", Long.toString(id)));
    }

    public record Note(String note) {}
}
