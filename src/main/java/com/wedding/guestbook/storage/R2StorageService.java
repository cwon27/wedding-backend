package com.wedding.guestbook.storage;

import java.util.LinkedHashMap;
import java.util.Map;

import com.wedding.guestbook.config.AppProperties;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Cloudflare R2 (STORAGE=r2). R2 는 S3 와 같은 API 라 AWS SDK 의 S3Client 로 부른다.
 *
 * <ul>
 * <li>공개 버킷: 캐릭터 그림·걷기 시트·웨딩 사진. 공개 주소(개발 r2.dev, 운영 커스텀 도메인)로 하객 폰이 바로 받는다 — 싱가포르 서버를 거치지 않는다.
 * <li>비공개 버킷: "private/" 로 시작하는 키 (원본 사진, AI 원본). 공개 주소를 붙이지 않는 버킷이라 주소를 알아도 열 수 없다.
 * </ul>
 * R2 는 내보내기(다운로드) 요금이 없다. 예식 뒤 백엔드를 내려도 그림은 남는다.
 */
public class R2StorageService implements StorageService {

	/** 캐릭터 그림은 만들 때마다 새 키라 같은 주소의 내용이 바뀌지 않는다 → 브라우저·CDN 이 오래 보관해도 된다 */
	static final String LONG_CACHE = "public, max-age=31536000, immutable";
	/** 웨딩 사진은 하객 폰에 남기지 않는다 (예전 GalleryCdnCacheFilter 와 같은 결정). 원본 사진도 */
	static final String NO_STORE = "no-store";

	private final S3Client s3;
	private final String publicBucket;
	private final String privateBucket;
	private final String publicUrl;

	public R2StorageService(S3Client s3, AppProperties.R2 config) {
		requireAll(config);
		this.s3 = s3;
		this.publicBucket = config.publicBucket();
		this.privateBucket = config.privateBucket();
		this.publicUrl = config.publicUrl().endsWith("/") ? config.publicUrl() : config.publicUrl() + "/";
	}

	@Override
	public void put(String key, byte[] content, String contentType) {
		s3.putObject(PutObjectRequest.builder()
				.bucket(bucket(key))
				.key(key)
				.contentType(contentType)
				.cacheControl(cacheControl(key))
				.build(), RequestBody.fromBytes(content));
	}

	@Override
	public byte[] get(String key) {
		return s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket(key)).key(key).build()).asByteArray();
	}

	@Override
	public void delete(String key) {
		// S3 API 는 없는 키를 지워도 성공으로 답한다
		s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket(key)).key(key).build());
	}

	@Override
	public String publicUrl(String key) {
		if (StorageService.isPrivate(key)) {
			throw new IllegalArgumentException("비공개 파일에는 공개 주소가 없다: " + key);
		}
		return publicUrl + key;
	}

	private String bucket(String key) {
		return StorageService.isPrivate(key) ? privateBucket : publicBucket;
	}

	private static String cacheControl(String key) {
		return StorageService.isPrivate(key) || key.startsWith("gallery/") ? NO_STORE : LONG_CACHE;
	}

	/** 빠진 값은 서버 시작 때 드러나게 (어느 .env 키인지 알려 준다) */
	private static void requireAll(AppProperties.R2 config) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("R2_ENDPOINT", config.endpoint());
		values.put("R2_ACCESS_KEY_ID", config.accessKeyId());
		values.put("R2_SECRET_ACCESS_KEY", config.secretAccessKey());
		values.put("R2_PUBLIC_BUCKET", config.publicBucket());
		values.put("R2_PRIVATE_BUCKET", config.privateBucket());
		values.put("R2_PUBLIC_URL", config.publicUrl());
		values.forEach((name, value) -> {
			if (value == null || value.isBlank()) {
				throw new IllegalStateException("STORAGE=r2 인데 " + name + " 값이 없다");
			}
		});
	}
}
