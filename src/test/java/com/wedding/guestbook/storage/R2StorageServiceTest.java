package com.wedding.guestbook.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.wedding.guestbook.config.AppProperties;

import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * 키 이름으로 공개·비공개 버킷을 고른다. 원본 사진이 공개 주소로 새면 안 된다 (캐릭터 id 는 정원 목록에 그대로 나간다).
 */
class R2StorageServiceTest {

	private static final AppProperties.R2 CONFIG = new AppProperties.R2("https://account.r2.cloudflarestorage.com",
			"key", "secret", "wedding-public", "wedding-private", "https://pub-abc.r2.dev/");

	private final S3Client s3 = mock(S3Client.class);
	private final R2StorageService storage = new R2StorageService(s3, CONFIG);

	@Test
	void 캐릭터_그림은_공개_버킷에_오래_캐시하게_올린다() {
		// 만들 때마다 새 키라 같은 주소의 내용이 바뀌지 않는다
		PutObjectRequest put = put("characters/x/sprite-ab12.webp", "image/webp");

		assertThat(put.bucket()).isEqualTo("wedding-public");
		assertThat(put.key()).isEqualTo("characters/x/sprite-ab12.webp");
		assertThat(put.contentType()).isEqualTo("image/webp");
		assertThat(put.cacheControl()).isEqualTo("public, max-age=31536000, immutable");
	}

	@Test
	void 원본_사진은_비공개_버킷에_올린다() {
		PutObjectRequest put = put("private/characters/x/photo.jpg", "image/jpeg");

		assertThat(put.bucket()).isEqualTo("wedding-private");
		assertThat(put.cacheControl()).isEqualTo("no-store");
	}

	@Test
	void 웨딩_사진은_하객_폰에_남지_않게_캐시하지_않는다() {
		PutObjectRequest put = put("gallery/abc.jpg", "image/jpeg");

		assertThat(put.bucket()).isEqualTo("wedding-public");
		assertThat(put.cacheControl()).isEqualTo("no-store");
	}

	@Test
	void 읽기와_지우기도_키로_버킷을_고른다() {
		when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
				.thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), new byte[] { 7 }));

		assertThat(storage.get("private/characters/x/photo.jpg")).containsExactly(7);
		storage.delete("characters/x/sprite-ab12.webp");

		ArgumentCaptor<GetObjectRequest> get = ArgumentCaptor.forClass(GetObjectRequest.class);
		verify(s3).getObjectAsBytes(get.capture());
		assertThat(get.getValue().bucket()).isEqualTo("wedding-private");
		ArgumentCaptor<DeleteObjectRequest> delete = ArgumentCaptor.forClass(DeleteObjectRequest.class);
		verify(s3).deleteObject(delete.capture());
		assertThat(delete.getValue().bucket()).isEqualTo("wedding-public");
		assertThat(delete.getValue().key()).isEqualTo("characters/x/sprite-ab12.webp");
	}

	@Test
	void 공개_주소는_공개_버킷_주소_뒤에_키를_붙인다() {
		assertThat(storage.publicUrl("characters/x/sprite-ab12.webp")).isEqualTo("https://pub-abc.r2.dev/characters/x/sprite-ab12.webp");
	}

	@Test
	void 비공개_파일에는_공개_주소를_만들지_않는다() {
		assertThatThrownBy(() -> storage.publicUrl("private/characters/x/photo.jpg"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 설정값이_비어_있으면_시작하지_않는다() {
		AppProperties.R2 missing = new AppProperties.R2("", "key", "secret", "wedding-public", "wedding-private", "https://pub-abc.r2.dev");

		assertThatThrownBy(() -> new R2StorageService(s3, missing)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("R2_ENDPOINT");
	}

	private PutObjectRequest put(String key, String contentType) {
		storage.put(key, new byte[] { 1, 2, 3 }, contentType);
		ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
		verify(s3).putObject(captor.capture(), any(RequestBody.class));
		return captor.getValue();
	}
}
