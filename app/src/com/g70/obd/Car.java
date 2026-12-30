package com.g70.obd;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Reads what the head unit already knows, from its own services. Nothing here sends anything to the car. */
final class Car implements Source {
    private static final String HSCAN = "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService", SYSTEM = "com.hkmc.micom.ISystemService", BCM = "com.hkmc.bcm.IBCMService";
    /** setCanSignalValue(3, x) only returns the engine speed. Options 0, 1, 2 and 4 WRITE: never use them. */
    private static final int READ_RPM = 3;

    private final Object hscan, bcm;
    private final Method rpm, speed, pedal, brake, started, odo, battery, range, fuel, washer, fluid;
    private final Method[] tire = new Method[4];
    private volatile int oilRaw = 0, coolantRaw = 0;
    private double lastRpm = Double.NaN;
    private long rpmChanged;
    private final Object listener, weather;     // kept: the head unit only holds their binders
    private volatile int outC, outF;
    private final Method[] window = new Method[4];
    private final Live slow = new Live();

    private final Turbo turbo;

    Car(Turbo t) throws Exception {
        turbo = t;
        hscan = service("tm_hscan_service", HSCAN);
        Object system = service("com.hkmc.micom.system", SYSTEM);
        bcm = service("com.hkmc.micom.bcm", BCM);
        rpm = Class.forName(HSCAN).getMethod("setCanSignalValue", int.class, int.class);
        speed = get(HSCAN, "getCarSpeed"); pedal = get(HSCAN, "getAccelPdlVal"); brake = get(HSCAN, "getCylPrsrVal"); started = get(HSCAN, "getVehicleStartStatus");
        odo = get(HSCAN, "getOdometer"); battery = get(HSCAN, "getBatSoc"); range = get(HSCAN, "getDistanceEmptyInfo"); fuel = get(HSCAN, "getLowFuelWarn"); washer = get(HSCAN, "getWasherFluidStatus");
        fluid = get(BCM, "getBrakeFluidSw");
        String[] n = {"FrontLeft", "FrontRight", "RearLeft", "RearRight"};
        for (int i = 0; i < 4; i++) tire[i] = get(HSCAN, "get" + n[i] + "TirePressureStatus");

        String[] w = {"Drv", "Ast", "RL", "RR"};
        for (int i = 0; i < 4; i++) window[i] = get(BCM, "get" + w[i] + "WdwOpenState");

        final Binder b = new Binder() {
            @Override protected boolean onTransact(int code, Parcel d, Parcel reply, int flags) {
                if (code == Turbo.MESSAGE) {
                    d.enforceInterface("com.hkmc.micom.INModeListener");
                    turbo.heard(code, d.createByteArray());
                } else if (code < IBinder.FIRST_CALL_TRANSACTION + 31) turbo.heard(code, null);
                if (code == 6) {                                        // onOilCoolantTemperature(byte[])
                    d.enforceInterface("com.hkmc.micom.INModeListener");
                    byte[] v = d.createByteArray();
                    if (v != null && v.length >= 2) { oilRaw = v[0]; coolantRaw = v[1]; }
                }
                if (reply != null) reply.writeNoException();
                return true;
            }
        };
        Class<?> l = Class.forName("com.hkmc.micom.INModeListener");
        listener = Proxy.newProxyInstance(Car.class.getClassLoader(), new Class<?>[] {l}, new InvocationHandler() {
            @Override public Object invoke(Object p, Method m, Object[] a) { return m.getName().equals("asBinder") ? b : null; }
        });
        Class.forName(SYSTEM).getMethod("registerNModeListener", l).invoke(system, listener);

        final Binder o = new Binder() {
            @Override protected boolean onTransact(int code, Parcel d, Parcel reply, int flags) {
                if (code == 0x13 || code == 0x14) {                     // onAmbientCelcius/FahrenheitTempChanged(int)
                    d.enforceInterface("com.hkmc.micom.ISystemListener");
                    if (code == 0x13) outC = d.readInt(); else outF = d.readInt();
                }
                if (reply != null) reply.writeNoException();
                return true;
            }
        };
        l = Class.forName("com.hkmc.micom.ISystemListener");
        weather = Proxy.newProxyInstance(Car.class.getClassLoader(), new Class<?>[] {l}, new InvocationHandler() {
            @Override public Object invoke(Object p, Method m, Object[] a) { return m.getName().equals("asBinder") ? o : null; }
        });
        Class.forName(SYSTEM).getMethod("addListener", l).invoke(system, weather);
    }

    private static Object service(String name, String itf) throws Exception {
        IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
        if (b == null) throw new IllegalStateException(name + " is not running yet");
        return Class.forName(itf + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
    }

    private static Method get(String itf, String name) throws Exception {
        for (Method m : Class.forName(itf).getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getName().equals(name) && (p.length == 0 || p.length == 1 && p[0] == byte.class)) return m;
        }
        throw new NoSuchMethodException(name);
    }

    private static Object call(Object o, Method m) throws Exception {
        try {
            return m.getParameterTypes().length == 0 ? m.invoke(o) : m.invoke(o, (byte) 0);     // 0: kilometres
        } catch (InvocationTargetException e) {
            throw new Exception(m.getName() + ": " + e.getCause(), e);
        }
    }

    private static double num(Object v) { return ((Number) v).doubleValue(); }
    private double num(Method m) throws Exception { return num(call(hscan, m)); }

    @Override public void read(Live l, boolean slowToo) throws Exception {
        long now = android.os.SystemClock.elapsedRealtime();
        double r = num(rpm.invoke(hscan, READ_RPM, 0));
        // A running engine never holds exactly the same speed; a frozen number is an old one.
        if (r != lastRpm) { if (!Double.isNaN(lastRpm)) rpmChanged = now; lastRpm = r; }
        l.running = r > 300 && rpmChanged > 0 && now - rpmChanged < 8000 && (Boolean) call(hscan, started);
        l.rpm = l.running ? r : 0;
        l.speed = num(speed); l.pedal = num(pedal); l.brake = num(brake);
        l.oil = Live.temp(oilRaw); l.coolant = Live.temp(coolantRaw);
        if (slowToo) {
            double o = num(odo);
            slow.odo = o > 0 ? o : Double.NaN;
            int b = (int) num(battery), d = (int) num(range);
            slow.battery = b > 0 && b <= 100 ? b : -1;
            slow.range = d >= 0 && d < 2000 ? d : -1;
            slow.fuelLow = (int) num(fuel); slow.washer = (int) num(washer); slow.brakeFluid = (int) num(call(bcm, fluid));
            for (int i = 0; i < 4; i++) { slow.tires[i] = (int) num(tire[i]); slow.windows[i] = (int) num(call(bcm, window[i])); }
        }
        l.odo = slow.odo; l.battery = slow.battery; l.range = slow.range; l.fuelLow = slow.fuelLow; l.washer = slow.washer; l.brakeFluid = slow.brakeFluid;
        System.arraycopy(slow.tires, 0, l.tires, 0, 4);
        System.arraycopy(slow.windows, 0, l.windows, 0, 4);
        l.outside = Live.outside(outC, outF);
    }
}
