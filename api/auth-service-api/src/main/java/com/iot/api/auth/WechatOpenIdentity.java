package com.iot.api.auth;

/** 微信开放平台网站应用授权结果（openid/unionid）。 */
public class WechatOpenIdentity {

    private String openid;
    private String unionid;

    public static WechatOpenIdentity of(String openid, String unionid) {
        WechatOpenIdentity identity = new WechatOpenIdentity();
        identity.openid = openid;
        identity.unionid = unionid;
        return identity;
    }

    public String getOpenid() { return openid; }
    public void setOpenid(String openid) { this.openid = openid; }
    public String getUnionid() { return unionid; }
    public void setUnionid(String unionid) { this.unionid = unionid; }
}
