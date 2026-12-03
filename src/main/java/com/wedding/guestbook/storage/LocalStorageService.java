package com.wedding.guestbook.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 개발용: ./storage 폴더에 저장하고 /files/** 로 내려준다 */
@Configuration
public class LocalStorageService implements StorageService, WebMvcConfigurer {

	private static final Path ROOT = Path.of("storage").toAbsolutePath().normalize();

	/** 갤러리 사진은 하객 폰(브라우저)에 남기지 않는다 — 웨딩 사진이라. 빠르게 하는 것은 Vercel CDN 몫 (GalleryCdnCacheFilter) */
	static final CacheControl GALLERY_BROWSER_CACHE = CacheControl.noStore();

	@Override
	public void put(String key, byte[] content, String contentType) {
		Path path = resolve(key);
		try {
			Files.createDirectories(path.getParent());
			Files.write(path, content);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public byte[] get(String key) {
		try {
			return Files.readAllBytes(resolve(key));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public void delete(String key) {
		try {
			Files.deleteIfExists(resolve(key));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** 상대 경로로 내려서 프론트 개발 서버 프록시(/files → 백엔드)를 그대로 탄다 */
	@Override
	public String publicUrl(String key) {
		return "/files/" + key;
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		// 더 구체적인 경로(/files/gallery/**)가 먼저 잡힌다
		registry.addResourceHandler("/files/gallery/**")
				.addResourceLocations(directory(ROOT.resolve("gallery")))
				.setCacheControl(GALLERY_BROWSER_CACHE);
		registry.addResourceHandler("/files/**").addResourceLocations(directory(ROOT));
	}

	/** 폴더 위치는 '/' 로 끝나야 그 안의 파일로 찾는다 (폴더가 아직 없으면 Path.toUri() 가 '/' 를 붙이지 않는다) */
	private static String directory(Path path) {
		String uri = path.toUri().toString();
		return uri.endsWith("/") ? uri : uri + "/";
	}

	private Path resolve(String key) {
		Path path = ROOT.resolve(key).normalize();
		if (!path.startsWith(ROOT)) {
			throw new IllegalArgumentException("잘못된 저장소 경로: " + key);
		}
		return path;
	}
}
