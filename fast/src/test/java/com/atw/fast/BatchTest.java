package com.atw.fast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class BatchTest implements RenderBackend {
    private int calls;
    @Override public boolean draw(Batch batch) {
        calls++;
        return batch.layout == Batch.HUD_QUADS_V1;
    }
    @Override public void release(long id) {}

    public static void main(String[] args) {
        BatchTest driver = new BatchTest();
        Batch b = new Batch();
        b.layout = Batch.HUD_QUADS_V1;
        b.count = 4;
        b.stride = 20;
        b.offset = 8;
        b.length = 80;
        b.atlas = 12;
        b.data = ByteBuffer.allocate(88).order(ByteOrder.nativeOrder());
        assert !b.submit(driver, true, false);
        b.data = ByteBuffer.allocateDirect(88).order(ByteOrder.nativeOrder());
        b.data.position(88);
        assert !b.submit(driver, true, true);
        assert !b.submit(driver, false, false);
        assert !b.submit(null, true, false);
        b.data.limit(87);
        assert !b.submit(driver, true, false);
        b.data.limit(88);
        b.count = Integer.MAX_VALUE;
        assert !b.submit(driver, true, false);
        b.count = 4;
        assert driver.calls == 0;
        assert b.submit(driver, true, false);
        assert driver.calls == 1 && b.data.position() == 87;
        b.layout++;
        assert !b.submit(driver, true, false);
        assert driver.calls == 2;
        b.projection[1] = 4;
        b.id = 17;
        b.depthWrite = true;
        b.reset();
        assert b.data == null && b.projection[1] == 0 && b.projection[15] == 1;
        assert b.id == 0 && !b.depthWrite && b.srcRgb == 770;
    }
}
