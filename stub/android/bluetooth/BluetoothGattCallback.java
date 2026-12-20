package android.bluetooth;
/** Build-only type. Never packaged. */
public abstract class BluetoothGattCallback {
    public void onConnectionStateChange(BluetoothGatt client,int status,int newState) {}
}
