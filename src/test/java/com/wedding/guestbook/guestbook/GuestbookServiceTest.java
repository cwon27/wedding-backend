package com.wedding.guestbook.guestbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockMultipartFile;

import com.wedding.guestbook.character.GuestCharacterRepository;
import com.wedding.guestbook.common.ApiException;
import com.wedding.guestbook.storage.StorageService;

class GuestbookServiceTest {

	private final GuestbookRepository guestbooks = mock(GuestbookRepository.class);
	private final GalleryPhotoRepository photos = mock(GalleryPhotoRepository.class);
	private final GuestCharacterRepository characters = mock(GuestCharacterRepository.class);
	private final StorageService storage = mock(StorageService.class);
	private final GuestbookService service = new GuestbookService(guestbooks, photos, characters, storage);

	@Test
	void 웨딩_사진은_20장까지만_올릴_수_있다() {
		Guestbook guestbook = mock(Guestbook.class);
		when(guestbook.getId()).thenReturn(1L);
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(guestbook));
		when(photos.countByGuestbookId(1L)).thenReturn((long) GuestbookService.MAX_GALLERY_PHOTOS);

		assertThatThrownBy(() -> service.addPhoto(new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[] { 1 })))
				.isInstanceOf(ApiException.class)
				.hasFieldOrPropertyWithValue("code", "GALLERY_FULL");
		verify(storage, never()).put(any(), any(), any());
	}

	@Test
	void 신랑_신부_멘트는_앞뒤_공백을_지우고_비어_있으면_없는_것으로_저장한다() {
		Guestbook guestbook = new Guestbook();
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(guestbook));

		GuestbookInfo saved = service.updateInfo(info("  와 주셔서 고마워요  ", "   "));

		assertThat(saved.groomMessage()).isEqualTo("와 주셔서 고마워요");
		assertThat(saved.brideMessage()).isNull();
	}

	@Test
	void 신랑_신부_멘트는_100자까지_저장된다() {
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(new Guestbook()));
		String hundred = "가".repeat(100);

		GuestbookInfo saved = service.updateInfo(info(hundred, null));

		assertThat(saved.groomMessage()).hasSize(100);
	}

	@Test
	void 신랑_신부_멘트가_너무_길면_거절한다() {
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(new Guestbook()));
		String tooLong = "가".repeat(GuestbookService.MAX_COUPLE_MESSAGE_LENGTH + 1);

		assertThatThrownBy(() -> service.updateInfo(info(null, tooLong)))
				.isInstanceOf(ApiException.class)
				.hasFieldOrPropertyWithValue("code", "INVALID_INFO");
	}

	private static GuestbookInfo info(String groomMessage, String brideMessage) {
		return new GuestbookInfo("문형준", "김채송", null, null, null, null, null, null, List.of(), List.of(), groomMessage,
				brideMessage);
	}

	@Test
	void 웨딩_사진_순서를_바꾸면_보낸_순서대로_자리가_매겨진다() {
		givenGuestbook();
		GalleryPhoto a = photo(1, 1), b = photo(2, 2), c = photo(3, 3);
		when(photos.findByGuestbookIdOrderByPositionAscIdAsc(1L)).thenReturn(List.of(a, b, c));

		service.reorderPhotos(List.of(3L, 1L, 2L));

		assertThat(c.getPosition()).isEqualTo(1);
		assertThat(a.getPosition()).isEqualTo(2);
		assertThat(b.getPosition()).isEqualTo(3);
	}

	@Test
	void 지금_사진들과_다른_목록으로는_순서를_바꾸지_않는다() {
		givenGuestbook();
		when(photos.findByGuestbookIdOrderByPositionAscIdAsc(1L)).thenReturn(List.of(photo(1, 1), photo(2, 2)));

		// 빠진 사진, 없는 사진, 같은 사진 두 번 (다른 창에서 지웠거나 올린 뒤의 오래된 목록)
		for (List<Long> stale : List.of(List.of(1L), List.of(1L, 2L, 9L), List.of(1L, 1L))) {
			assertThatThrownBy(() -> service.reorderPhotos(stale))
					.isInstanceOf(ApiException.class)
					.hasFieldOrPropertyWithValue("code", "INVALID_ORDER");
		}
	}

	@Test
	void 새로_올린_사진은_맨_뒤에_붙는다() {
		givenGuestbook();
		when(photos.maxPosition(1L)).thenReturn(5);
		when(photos.save(any())).thenAnswer(inv -> {
			GalleryPhoto saved = inv.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 7L); // DB 가 매기는 id 흉내
			return saved;
		});

		service.addPhoto(new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[] { 1 }));

		ArgumentCaptor<GalleryPhoto> saved = ArgumentCaptor.forClass(GalleryPhoto.class);
		verify(photos).save(saved.capture());
		assertThat(saved.getValue().getPosition()).isEqualTo(6);
	}

	private void givenGuestbook() {
		Guestbook guestbook = mock(Guestbook.class);
		when(guestbook.getId()).thenReturn(1L);
		when(guestbooks.findFirstByOrderByIdAsc()).thenReturn(Optional.of(guestbook));
	}

	private static GalleryPhoto photo(long id, int position) {
		GalleryPhoto photo = new GalleryPhoto(1L, "gallery/" + id + ".jpg", position);
		ReflectionTestUtils.setField(photo, "id", id);
		return photo;
	}
}
