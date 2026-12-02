package com.wedding.guestbook.guestbook;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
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
}
