package org.springframework.batch.admin.domain;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

public final class BatchDates {

	private BatchDates() {
	}

	public static Date toDate(LocalDateTime time) {
		return time == null ? null : Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
	}

}
