package org.forpdi.core.notification;

import java.io.Serializable;

public enum NotificationType implements Serializable{
	WELCOME(1, true),
	ACCESSLEVEL_CHANGED(2, false),
	PERMISSION_CHANGED(3, false),
	PLAN_MACRO_CREATED(4, false),
	PLAN_CREATED(5, false),
	ATTRIBUTED_RESPONSIBLE(6, false),
	GOAL_CLOSED(7, false),
	PLAN_CLOSE_TO_MATURITY(8, false),
	GOAL_CLOSE_TO_MATURITY(9, false),
	LATE_GOAL(10, false),
	INVITE_USER(11, true),
	RECOVER_PASSWORD(12, true),
	ACTION_PLAN_CLOSED(13, false),
	LATE_ACTION_PLAN(14, false),
	ACTION_PLAN_CLOSE_TO_MATURITY(15, false),
	SEND_MESSAGE(16, false),
	DATE_ATTRIBUTE_UPDATED(17, false),
	GOAL_OPENED(18, false),
	FORRISCO_PROCESS_CREATED(19, true),
	FORRISCO_RISK_CLOSE_TO_MATURITY(20, false),
	FORRISCO_USER_LINKED_TO_RISK(20, false);

	
	private Integer value;
	private boolean onlyEmail;
	
	public Integer getValue() {
		return value;
	}

	public void setValue(Integer value) {
		this.value = value;
	}

	public boolean isOnlyEmail() {
		return onlyEmail;
	}

	public void setOnlyEmail(boolean onlyEmail) {
		this.onlyEmail = onlyEmail;
	}
	
	private NotificationType(int value, boolean onlyEmail){
		this.value = value;
		this.onlyEmail = onlyEmail;
	}
}
