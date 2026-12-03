package com.wedding.guestbook.guestbook;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 예식 정보. 하객 화면(GET /api/guestbook)이 받고, 관리자 화면(PUT /api/admin/guestbook)이 보낸다.
 * 프론트 @wedding/api 의 GuestbookInfo 와 같은 모양.
 */
public record GuestbookInfo(
		String groomName,
		String brideName,
		OffsetDateTime weddingAt,
		String venueName,
		String venueAddress,
		String transitSubway,
		String transitBus,
		String transitParking,
		List<Guestbook.Account> groomAccounts,
		List<Guestbook.Account> brideAccounts,
		/** 정원 단상 위 신랑·신부 말풍선에 기본 멘트와 번갈아 나오는 멘트 (각 1개, 없으면 null) */
		String groomMessage,
		String brideMessage) {

	static GuestbookInfo of(Guestbook g) {
		return new GuestbookInfo(g.getGroomName(), g.getBrideName(), g.getWeddingAt(), g.getVenueName(), g.getVenueAddress(),
				g.getTransitSubway(), g.getTransitBus(), g.getTransitParking(), g.getGroomAccounts(), g.getBrideAccounts(),
				g.getGroomMessage(), g.getBrideMessage());
	}
}
