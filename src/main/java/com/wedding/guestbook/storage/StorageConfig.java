package com.wedding.guestbook.storage;

import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.wedding.guestbook.config.AppProperties;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * 저장소 고르기. .env 의 STORAGE 값(local | r2)만 바꾸면 된다. 나머지 코드는 StorageService 만 안다.
 * 알 수 없는 값은 서버 시작 때 예외 (GenerationConfig 와 같은 방식).
 */
@Configuration
public class StorageConfig implements WebMvcConfigurer {

	private final AppProperties props;
	private final StorageService storage;

	public StorageConfig(AppProperties props) {
		this.props = props;
		this.storage = switch (props.storage().type()) {
			case "local" -> new LocalStorageService();
			case "r2" -> new R2StorageService(s3(props.storage().r2()), props.storage().r2());
			default -> throw new IllegalStateException("알 수 없는 저장소: " + props.storage().type());
		};
	}

	@Bean
	StorageService storageService() {
		return storage;
	}

	/** 로컬 폴더일 때만 /files/** 로 내려준다. R2 는 하객 폰이 공개 버킷 주소에서 바로 받는다 */
	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		if (storage instanceof LocalStorageService local) {
			local.addResourceHandlers(registry);
		}
	}

	/**
	 * region 은 R2 가 "auto" 를 쓴다. 체크섬은 필요할 때만 — AWS SDK 2.30 부터 기본으로 붙이는 새 체크섬 헤더를
	 * R2 가 다 받지 않아서 Cloudflare 가 이 설정을 권한다.
	 */
	private static S3Client s3(AppProperties.R2 r2) {
		if (r2 == null || r2.endpoint() == null || r2.endpoint().isBlank()) {
			throw new IllegalStateException("STORAGE=r2 인데 R2_ENDPOINT 값이 없다");
		}
		return S3Client.builder()
				.endpointOverride(URI.create(r2.endpoint()))
				.region(Region.of("auto"))
				.credentialsProvider(StaticCredentialsProvider.create(
						AwsBasicCredentials.create(r2.accessKeyId(), r2.secretAccessKey())))
				.forcePathStyle(true)
				.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
				.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
				.httpClient(UrlConnectionHttpClient.create())
				.build();
	}
}
