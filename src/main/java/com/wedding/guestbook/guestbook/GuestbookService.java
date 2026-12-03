package com.wedding.guestbook.guestbook;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.wedding.guestbook.character.GuestCharacterRepository;
import com.wedding.guestbook.common.ApiException;
import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;

/** 예식 정보, 웨딩 갤러리, 관리자 현황 */
@Service
@RequiredArgsConstructor
public class GuestbookService {

	/** 웨딩 갤러리 최대 장수. 하객 폰이 한 번에 받는 양을 생각해 제한한다 */
	public static final int MAX_GALLERY_PHOTOS = 20;

	/** 신랑·신부 말풍선 멘트 최대 글자 수 (하객 메시지와 같은 100자. 말풍선은 최대 폭에서 줄바꿈된다). V8 의 컬럼도 varchar(100) */
	public static final int MAX_COUPLE_MESSAGE_LENGTH = 100;
	private static final Map<String, String> PHOTO_EXTENSIONS = Map.of(
			"image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

	private final GuestbookRepository guestbooks;
	private final GalleryPhotoRepository photos;
	private final GuestCharacterRepository characters;
	private final StorageService storage;

	/** 관리자 현황: 지금 캐릭터 수 / 상한 */
	public record Status(long characterCount, int maxCharacters, long galleryCount, int maxGalleryPhotos) {
	}

	public record Photo(long id, String url) {
	}

	@Transactional(readOnly = true)
	public GuestbookInfo info() {
		return GuestbookInfo.of(guestbook());
	}

	@Transactional
	public GuestbookInfo updateInfo(GuestbookInfo info) {
		if (isBlank(info.groomName()) || isBlank(info.brideName())) {
			throw ApiException.badRequest("INVALID_INFO", "신랑과 신부 이름을 입력해 주세요.");
		}
		Guestbook guestbook = guestbook();
		guestbook.updateInfo(new GuestbookInfo(info.groomName().strip(), info.brideName().strip(), info.weddingAt(),
				info.venueName(), info.venueAddress(), info.transitSubway(), info.transitBus(), info.transitParking(),
				info.groomAccounts() == null ? List.of() : info.groomAccounts(),
				info.brideAccounts() == null ? List.of() : info.brideAccounts(), coupleMessage(info.groomMessage()),
				coupleMessage(info.brideMessage())));
		return GuestbookInfo.of(guestbook);
	}

	/** 앞뒤 공백을 지우고, 비었으면 null (= 기본 멘트만 나온다). 너무 길면 400 */
	private static String coupleMessage(String message) {
		if (isBlank(message)) {
			return null;
		}
		String stripped = message.strip();
		if (stripped.length() > MAX_COUPLE_MESSAGE_LENGTH) {
			throw ApiException.badRequest("INVALID_INFO",
					"신랑·신부 멘트는 %d자까지 쓸 수 있어요.".formatted(MAX_COUPLE_MESSAGE_LENGTH));
		}
		return stripped;
	}

	@Transactional(readOnly = true)
	public Status status() {
		Guestbook guestbook = guestbook();
		return new Status(characters.countByGuestbookId(guestbook.getId()), guestbook.getMaxCharacters(),
				photos.countByGuestbookId(guestbook.getId()), MAX_GALLERY_PHOTOS);
	}

	@Transactional(readOnly = true)
	public List<Photo> gallery() {
		return photos.findByGuestbookIdOrderByIdAsc(guestbook().getId()).stream()
				.map(p -> new Photo(p.getId(), storage.publicUrl(p.getImageKey())))
				.toList();
	}

	@Transactional
	public Photo addPhoto(MultipartFile file) {
		Guestbook guestbook = guestbook();
		if (photos.countByGuestbookId(guestbook.getId()) >= MAX_GALLERY_PHOTOS) {
			throw ApiException.conflict("GALLERY_FULL", "웨딩 사진은 %d장까지 올릴 수 있어요.".formatted(MAX_GALLERY_PHOTOS));
		}
		String extension = file == null || file.isEmpty() ? null : PHOTO_EXTENSIONS.get(file.getContentType());
		if (extension == null) {
			throw ApiException.badRequest("INVALID_PHOTO", "JPG, PNG, WEBP 사진만 올릴 수 있어요.");
		}
		String key = "gallery/%s.%s".formatted(UUID.randomUUID(), extension);
		storage.put(key, bytes(file), file.getContentType());
		GalleryPhoto photo = photos.save(new GalleryPhoto(guestbook.getId(), key));
		return new Photo(photo.getId(), storage.publicUrl(key));
	}

	@Transactional
	public void deletePhoto(long id) {
		GalleryPhoto photo = photos.findById(id)
				.orElseThrow(() -> ApiException.notFound("NO_PHOTO", "사진을 찾을 수 없어요."));
		photos.delete(photo);
		storage.delete(photo.getImageKey());
	}

	private Guestbook guestbook() {
		return guestbooks.findFirstByOrderByIdAsc()
				.orElseThrow(() -> ApiException.notFound("NO_GUESTBOOK", "방명록이 아직 준비되지 않았어요."));
	}

	private static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	private static byte[] bytes(MultipartFile file) {
		try {
			return file.getBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
