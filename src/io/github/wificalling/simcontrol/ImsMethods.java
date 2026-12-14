package io.github.wificalling.simcontrol;

import java.lang.reflect.Method;

final class ImsMethods {
    static Method find(Class<?> type, String name, Class<?>... params) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method method = c.getDeclaredMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException inherited) {
                // Some Qualcomm implementations declare the sender API in a base class.
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }
}
