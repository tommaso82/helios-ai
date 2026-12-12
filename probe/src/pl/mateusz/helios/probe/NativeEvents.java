package pl.mateusz.helios.probe;

import android.os.*;
import java.util.function.Consumer;

// MediaShell AssistantCallbackDispatcher is multi-client. Never register the
// single UI callback in AssistantCoreService. MediaShell removes dead binders.
final class NativeEvents extends Binder {
    private static final String SERVICE="com.google.assistant.IAssistantService";
    private static final String CALLBACK="com.google.assistant.IAssistantCallback";
    private static NativeEvents shared;
    private static IBinder registeredService;
    private volatile Consumer<byte[]> sink;
    private volatile long until;
    private NativeEvents(){attachInterface(null,CALLBACK);}
    static synchronized NativeEvents attach(IBinder service,Consumer<byte[]> listener)throws RemoteException{
        if(service==null||!SERVICE.equals(service.getInterfaceDescriptor()))throw new RemoteException("AssistantService descriptor mismatch");
        if(shared!=null&&registeredService!=null&&registeredService.equals(service)&&registeredService.isBinderAlive()){shared.sink=listener;return shared;}
        NativeEvents cb=new NativeEvents();cb.sink=listener;
        Parcel p=Parcel.obtain(),r=Parcel.obtain();
        try{p.writeInterfaceToken(SERVICE);p.writeStrongBinder(cb);
            if(!service.transact(1,p,r,0))throw new RemoteException("registerCallback not handled");
            r.readException();
        }finally{p.recycle();r.recycle();}
        if(shared!=null)shared.detach();shared=cb;registeredService=service;return cb;
    }
    void captureFor(long millis){until=SystemClock.elapsedRealtime()+millis;}
    void detach(){sink=null;until=0;}
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code==INTERFACE_TRANSACTION){if(reply!=null)reply.writeString(CALLBACK);return true;}
        if(code<1||code>11)return super.onTransact(code,data,reply,flags);
        data.enforceInterface(CALLBACK);
        if(code==10){if(reply!=null){reply.writeNoException();reply.writeInt(1);}return true;}
        // Ignore speech, frame, device-action and other callbacks without reading or retaining them.
        if(code==9&&SystemClock.elapsedRealtime()<=until){
            Consumer<byte[]> c=sink;
            if(c!=null){byte[] bytes=data.createByteArray();if(bytes!=null&&bytes.length<=TimedProtocol.MAX_BYTES)c.accept(bytes);}
        }
        if(reply!=null&&(flags&IBinder.FLAG_ONEWAY)==0)reply.writeNoException();
        return true;
    }
}
