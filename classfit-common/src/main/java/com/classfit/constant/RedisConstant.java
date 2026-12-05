package com.classfit.constant;

public class RedisConstant {
    public static final String LOGIN_TOKEN_KEY = "login:token:";
    public static final String LOGIN_FAIL_KEY = "login:fail:admin:";
    public static final String SCHEDULE_STOCK_KEY = "schedule:stock:";
    public static final String COUPON_STOCK_KEY = "coupon:stock:";

    /** 幂等键统一前缀：idem:{biz}:{userId}:{key}（2.7） */
    public static final String IDEM_PREFIX = "idem:";

    /** 防重复下单锁：booking:lock:{userId}:{scheduleId}（SET NX EX 10s） */
    public static final String BOOKING_LOCK_KEY = "booking:lock:";

    /** 场次级串行化锁（候补递补确认用） */
    public static final String SCHEDULE_LOCK_KEY = "schedule:lock:";

    /** 候补队列 ZSet：waitlist:queue:{scheduleId} */
    public static final String WAITLIST_QUEUE_KEY = "waitlist:queue:";

    /** 核销码反查：checkin:code:{code} -> bookingId */
    public static final String CHECKIN_CODE_KEY = "checkin:code:";

    /** 领券限领锁：coupon:lock:{userId}:{couponId}（SET NX EX 5s） */
    public static final String COUPON_LOCK_KEY = "coupon:lock:";

    /** 积分兑换防重锁：goods:lock:{goodsId} */
    public static final String GOODS_LOCK_KEY = "goods:lock:";

}