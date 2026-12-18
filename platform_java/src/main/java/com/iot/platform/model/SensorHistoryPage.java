package com.iot.platform.model;

import java.util.List;

/** 传感器历史分页结果：total 为时间范围内该传感器的点数，data 为当前页读数。 */
public class SensorHistoryPage {

    private long total;
    private List<SensorReading> data;

    public SensorHistoryPage() {
    }

    public SensorHistoryPage(long total, List<SensorReading> data) {
        this.total = total;
        this.data = data;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public List<SensorReading> getData() {
        return data;
    }

    public void setData(List<SensorReading> data) {
        this.data = data;
    }
}
