package cn.dragonfruit.growth.account;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.security.Actor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class Avatars {
    private static final Logger LOG = LoggerFactory.getLogger(Avatars.class);
    private static final String LEGACY_SEED = "assets/seed/测试图片.jpg";
    private static final String RED_SAMPLE = "assets/seed/varieties/red-flesh.jpg";
    private static final String WHITE_SAMPLE = "assets/seed/varieties/white-flesh.jpg";
    private static final String YELLOW_SAMPLE = "assets/seed/varieties/yellow-pitaya.jpg";
    private static final Set<String> SAMPLES = Set.of(RED_SAMPLE, WHITE_SAMPLE, YELLOW_SAMPLE);
    private static final Set<String> PORTRAITS = Set.of(
            "assets/seed/portraits/stefan-stefancik.jpg", "assets/seed/portraits/jake-nackos.jpg",
            "assets/seed/portraits/andrea-piacquadio.jpg", "assets/seed/portraits/pixabay.jpg");
    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private final AccountService accounts;
    private final Path assets;
    private final Path uploads;

    public Avatars(AccountService accounts, @Value("${dfg.avatar-dir}") String configuredDir) {
        this.accounts = accounts;
        var working = Path.of("").toAbsolutePath().normalize();
        var repository = working;
        while (repository != null && !Files.isRegularFile(repository.resolve(RED_SAMPLE))
                && !Files.isRegularFile(repository.resolve(LEGACY_SEED))) repository = repository.getParent();
        assets = repository == null ? working : repository;
        uploads = (configuredDir.isBlank() ? assets.resolve("local-data/avatars") : Path.of(configuredDir)).toAbsolutePath().normalize();
    }

    public ResponseEntity<FileSystemResource> download(Actor actor) {
        String key = accounts.avatarPath(actor.id());
        if (key == null) throw Problem.missing("头像");
        return load(key, PORTRAITS.contains(key) || LEGACY_SEED.equals(key));
    }

    public ResponseEntity<FileSystemResource> sample() {
        return load(RED_SAMPLE, true);
    }

    public ResponseEntity<FileSystemResource> sample(String key, String cultivar) {
        if (key != null && SAMPLES.contains(key)) return load(key, true);
        if (LEGACY_SEED.equals(key)) {
            return load(switch (cultivar) {
                case "白心火龙果" -> WHITE_SAMPLE;
                case "黄皮火龙果" -> YELLOW_SAMPLE;
                default -> RED_SAMPLE;
            }, true);
        }
        throw Problem.missing("品种样图");
    }

    private ResponseEntity<FileSystemResource> load(String key, boolean bundled) {
        Path path = bundled ? assets.resolve(key) : ownedFile(key);
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw Problem.missing("头像或示例图片");
        MediaType type = key.endsWith(".png") || LEGACY_SEED.equals(key) ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.noStore().cachePrivate())
                .body(new FileSystemResource(path));
    }

    public Object upload(Actor actor, MultipartFile file) throws IOException {
        if (file.getSize() == 0) throw Problem.invalid("请选择头像文件");
        if (file.getSize() > MAX_BYTES) throw new Problem(413, "FILE_TOO_LARGE", "头像大小不能超过 2 MiB", null);
        String suffix = imageSuffix(file);
        String key = UUID.randomUUID() + suffix;
        Files.createDirectories(uploads);
        Path path = ownedFile(key);
        Path temporary = Files.createTempFile(uploads, "avatar-", ".part");
        try {
            file.transferTo(temporary);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, path);
            }
            String old;
            try {
                old = accounts.changeAvatar(actor, key);
            } catch (RuntimeException e) {
                cleanup(key);
                throw e;
            }
            cleanup(old);
            return accounts.profile(actor.id());
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public Object reset(Actor actor) {
        cleanup(accounts.changeAvatar(actor, null));
        return accounts.profile(actor.id());
    }

    private String imageSuffix(MultipartFile file) {
        String name = String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        try (var stream = file.getInputStream(); var input = ImageIO.createImageInputStream(stream)) {
            if (input == null) throw Problem.invalid("头像格式无效");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw Problem.invalid("只支持 JPG、JPEG 或 PNG 头像");
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                boolean png = format.equals("png") && name.endsWith(".png");
                boolean jpeg = format.equals("jpeg") && (name.endsWith(".jpg") || name.endsWith(".jpeg"));
                if (!png && !jpeg) throw Problem.invalid("头像内容与文件扩展名不符");
                reader.setInput(input, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 16_000_000) throw Problem.invalid("头像尺寸过大");
                if (reader.read(0) == null) throw Problem.invalid("头像无法解码");
                return png ? ".png" : ".jpg";
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw Problem.invalid("头像文件损坏或无法读取");
        }
    }

    private Path ownedFile(String key) {
        if (!key.matches("[a-f0-9-]{36}\\.(jpg|png)")) throw Problem.missing("头像");
        Path file = uploads.resolve(key).normalize();
        if (!uploads.equals(file.getParent())) throw Problem.missing("头像");
        return file;
    }

    private void cleanup(String key) {
        if (key == null || LEGACY_SEED.equals(key) || PORTRAITS.contains(key)) return;
        try {
            Files.deleteIfExists(ownedFile(key));
        } catch (IOException | Problem e) {
            LOG.warn("Could not clean up an obsolete avatar file");
        }
    }
}
