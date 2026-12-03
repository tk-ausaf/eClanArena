package com.eclanarena.media;

import com.eclanarena.common.ApiException;
import com.eclanarena.config.AppProperties;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.SetBucketPolicyArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

/**
 * Logos and avatars live in S3-compatible object storage (MinIO locally, Cloudflare R2 in production) and browsers
 * load them straight from the store's public URL ({@code app.storage.public-prefix}), never through the API.
 * Uploads must be images up to 2 MB; they are decoded, downscaled to at most 512 px and re-encoded,
 * which strips metadata and anything that is not pixels.
 * Note: the JDK has no WebP encoder, so images are re-encoded as PNG; swap in a WebP encoder when one is
 * approved for the dependency list.
 */
@Service
public class StorageService {
    private static final Logger log = LoggerFactory.getLogger(StorageService.class);
    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_DIM = 512;
    private static final Set<String> TYPES = Set.of("image/png", "image/jpeg", "image/webp", "image/gif");

    private final MinioClient client;
    private final AppProperties.Storage cfg;

    public StorageService(AppProperties props) {
        this.cfg = props.storage();
        MinioClient.Builder b = MinioClient.builder().endpoint(cfg.endpoint()).credentials(cfg.accessKey(), cfg.secretKey());
        // R2 needs region "auto"; without a region the client asks the store for the bucket's location first.
        if (cfg.hasRegion()) b.region(cfg.region());
        this.client = b.build();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureBucket() {
        if (cfg.hasRegion()) {
            // Managed stores (R2): the bucket and its public access are set up in the provider's dashboard, and
            // R2 has no bucket policies. The upload token is usually limited to objects, so don't touch the bucket.
            log.info("Using managed object storage bucket '{}'; images are served from {}", cfg.bucket(), cfg.publicPrefix());
            return;
        }
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(cfg.bucket()).build())) {
                client.makeBucket(MakeBucketArgs.builder().bucket(cfg.bucket()).build());
            }
            String policy = """
                {"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"AWS":["*"]},
                "Action":["s3:GetObject"],"Resource":["arn:aws:s3:::%s/*"]}]}""".formatted(cfg.bucket());
            client.setBucketPolicy(SetBucketPolicyArgs.builder().bucket(cfg.bucket()).config(policy).build());
        } catch (Exception e) {
            log.warn("Object storage not ready ({}); uploads will fail until it is.", e.getMessage());
        }
    }

    /** Stores the image under folder/name.png and returns its public URL (publicPrefix + "/" + key). */
    public String storeImage(MultipartFile file, String folder, String name) {
        if (file == null || file.isEmpty()) throw ApiException.validation("Choose an image to upload.");
        if (file.getSize() > MAX_BYTES) throw ApiException.validation("Images can be up to 2 MB.");
        if (file.getContentType() == null || !TYPES.contains(file.getContentType())) {
            throw ApiException.validation("Upload a PNG or JPG image.");
        }
        BufferedImage img;
        try {
            img = ImageIO.read(file.getInputStream());
        } catch (IOException e) {
            img = null;
        }
        if (img == null) throw ApiException.validation("That file isn't an image we can read. Use PNG or JPG.");
        byte[] png = encode(downscale(img));
        String key = folder + "/" + name + "-" + System.currentTimeMillis() + ".png";
        try {
            client.putObject(PutObjectArgs.builder().bucket(cfg.bucket()).object(key)
                    .stream(new ByteArrayInputStream(png), png.length, -1).contentType("image/png").build());
        } catch (Exception e) {
            log.error("Upload failed", e);
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL",
                    "Uploads are unavailable right now. Try again soon.");
        }
        String prefix = cfg.publicPrefix().endsWith("/")
                ? cfg.publicPrefix().substring(0, cfg.publicPrefix().length() - 1) : cfg.publicPrefix();
        return prefix + "/" + key;
    }

    /**
     * Deletes an image this service stored earlier, identified by the URL it returned. Best effort: URLs from
     * elsewhere (Google profile photos, an older public prefix) are ignored, and failures are only logged, since a
     * leftover file is harmless. Call it after the new URL has been saved.
     */
    public void deleteImage(String url) {
        String key = keyOf(url);
        if (key == null) return;
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(cfg.bucket()).object(key).build());
        } catch (Exception e) {
            log.warn("Could not delete old image {}: {}", key, e.getMessage());
        }
    }

    private String keyOf(String url) {
        if (url == null || url.isBlank()) return null;
        String prefix = cfg.publicPrefix().endsWith("/") ? cfg.publicPrefix() : cfg.publicPrefix() + "/";
        if (!url.startsWith(prefix)) return null;
        String key = url.substring(prefix.length());
        // only keys this service creates: logos/... or avatars/..., no path tricks
        if (!(key.startsWith("logos/") || key.startsWith("avatars/")) || key.contains("..")) return null;
        return key;
    }

    private static BufferedImage downscale(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        double scale = Math.min(1.0, (double) MAX_DIM / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale)), nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static byte[] encode(BufferedImage img) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw ApiException.validation("Could not process that image.");
        }
    }
}
