// Standalone Windows game. Uses only Win32 and the standard Direct3D 9 SDK.
#define COBJMACROS
#include <windows.h>
#include <d3d9.h>
#include <math.h>
#include <stdio.h>
#include <string.h>
#define CMD(f,...) IDirect3DDevice9_##f(dev,__VA_ARGS__)
#define INK 0xff101130
#define GOLD 0xffffc540
#define HOT 0xffff643e
#define ICE 0xff46ffeb
typedef struct { float x,y,z; DWORD c; } V;
typedef struct { float x,y,z,rhw; DWORD c; } Pixel;
enum { QUADS=384 };
static V mesh[320];
static Pixel ui[4*QUADS];
static IDirect3DVertexBuffer9 *backdrop,*overlay,*track,*objects;
static IDirect3DIndexBuffer9 *quads;
static UINT skyCount;
static void requireDraw(HRESULT hr) {
    if(FAILED(hr)) ExitProcess(4);
}
static void writeVB(IDirect3DVertexBuffer9 *buffer,const void *src,UINT bytes,DWORD flags) {
    void *dst;
    requireDraw(IDirect3DVertexBuffer9_Lock(buffer,0,bytes,&dst,flags));
    memcpy(dst,src,bytes);
    requireDraw(IDirect3DVertexBuffer9_Unlock(buffer));
}
static int vn,pn,lane,target=1,points,lives=3,phase,serial;
static float tumble,distance=27,player;
static IDirect3DDevice9 *dev;
static HWND window;
static void face(V a,V b,V c,DWORD col) {
    if(vn+3>(int)(sizeof(mesh)/sizeof(*mesh))) ExitProcess(5);
    a.c=b.c=c.c=col;
    mesh[vn++]=a; mesh[vn++]=b; mesh[vn++]=c;
}
static void rect(float x,float y,float w,float h,DWORD col) {
    Pixel a={x,y,0,1,col},b={x+w,y,0,1,col},c={x+w,y+h,0,1,col},d={x,y+h,0,1,col};
    if(pn+4>4*QUADS) ExitProcess(5);
    ui[pn++]=a; ui[pn++]=b; ui[pn++]=c; ui[pn++]=d;
}
static void paint(IDirect3DVertexBuffer9 *vertices,UINT n) {
    CMD(SetFVF,D3DFVF_XYZRHW|D3DFVF_DIFFUSE);
    CMD(SetRenderState,D3DRS_ZENABLE,FALSE);
    requireDraw(CMD(SetStreamSource,0,vertices,0,sizeof(Pixel)));
    requireDraw(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,0,0,n,0,n/2));
}
// Build the unchanged sky once. Each quad uses four vertices and six shared indices.
static void geometry(void) {
    requireDraw(CMD(CreateIndexBuffer,QUADS*6*sizeof(WORD),D3DUSAGE_WRITEONLY,D3DFMT_INDEX16,
                    D3DPOOL_MANAGED,&quads,NULL));
    WORD *ix;
    requireDraw(IDirect3DIndexBuffer9_Lock(quads,0,0,(void**)&ix,0));
    for(UINT i=0;i<QUADS;i++) {
        WORD a=i*4;
        *ix++=a; *ix++=a+1; *ix++=a+2; *ix++=a; *ix++=a+2; *ix++=a+3;
    }
    requireDraw(IDirect3DIndexBuffer9_Unlock(quads));
    requireDraw(CMD(SetIndices,quads));
    DWORD dynamic=D3DUSAGE_DYNAMIC|D3DUSAGE_WRITEONLY;
    requireDraw(CMD(CreateVertexBuffer,4*80*sizeof(Pixel),dynamic,0,D3DPOOL_DEFAULT,&overlay,NULL));
    requireDraw(CMD(CreateVertexBuffer,4*5*sizeof(float),dynamic,0,D3DPOOL_DEFAULT,&track,NULL));
    requireDraw(CMD(CreateVertexBuffer,sizeof(mesh),dynamic,0,D3DPOOL_DEFAULT,&objects,NULL));
    for(int i=0;i<75;i++) rect(0,i*4,800,4,INK+(i<<16)+(i/3<<8)+i);
    for(int i=1;i<=105;i++) rect((i*193)%800,(i*i*51)%255,2,2,0xfff6ccff);
    for(int i=-88;i<=88;i++) {
        if(i>30 && i%12<3) continue;
        float r=sqrtf(88*88-i*i);
        rect(400-r,141+i,2*r,1,0xffffdb51-((i+88)*161));
    }
    skyCount=pn; pn=0;
    requireDraw(CMD(CreateVertexBuffer,skyCount*sizeof(Pixel),D3DUSAGE_WRITEONLY,0,
                    D3DPOOL_MANAGED,&backdrop,NULL));
    writeVB(backdrop,ui,skyCount*sizeof(Pixel),0);
}
// A tiled runway on the ground plane, using ordinary D3D9 managed textures.
static IDirect3DTexture9 *road;
static BOOL makeRoad(void) {
    if(FAILED(CMD(CreateTexture,128,128,1,0,D3DFMT_A8R8G8B8,D3DPOOL_MANAGED,&road,NULL)))
        return FALSE;
    D3DLOCKED_RECT lock;
    if(FAILED(IDirect3DTexture9_LockRect(road,0,&lock,NULL,0))) return FALSE;
    for(int y=0;y<128;y++) {
        DWORD *row=(DWORD*)((BYTE*)lock.pBits+y*lock.Pitch);
        for(int x=0;x<128;x++) {
            int a=abs(x-64), groove=(y+a/2)%128;
            DWORD col=0xff211d48+((a+8)/8)*0x010105;
            if(a>=56 || y<3) col=0xff171334;
            if(a==55 || y==3) col=0xff6a528f;
            if(a>=58 && a<=61 && y>10 && y<98) col=0xffff419d;
            if(a<39 && ((groove>74 && groove<87) || (groove>93 && groove<99)))
                col=groove<87?0xffff428d:0xffa646a0;
            if(a>44 && a<50 && y%16<5) col=0xffffac71;
            row[x]=col;
        }
    }
    if(FAILED(IDirect3DTexture9_UnlockRect(road,0))) return FALSE;
    CMD(SetSamplerState,0,D3DSAMP_ADDRESSU,D3DTADDRESS_WRAP);
    CMD(SetSamplerState,0,D3DSAMP_ADDRESSV,D3DTADDRESS_WRAP);
    CMD(SetSamplerState,0,D3DSAMP_MAGFILTER,D3DTEXF_LINEAR);
    CMD(SetSamplerState,0,D3DSAMP_MINFILTER,D3DTEXF_LINEAR);
    return TRUE;
}
static void world(void) {
    typedef struct { float x,y,z,u,v; } Tile;
    float v=distance*.25f;
    Tile floor[]={{-4.8f,-1,1,0,v-.25f},{4.8f,-1,1,3,v-.25f},
                  {4.8f,-1,60,3,v-15},{-4.8f,-1,60,0,v-15}};
    writeVB(track,floor,sizeof(floor),D3DLOCK_DISCARD);
    CMD(SetRenderState,D3DRS_ZENABLE,TRUE);
    CMD(SetFVF,D3DFVF_XYZ|D3DFVF_TEX1);
    CMD(SetTexture,0,(IDirect3DBaseTexture9*)road);
    requireDraw(CMD(SetStreamSource,0,track,0,sizeof(Tile)));
    requireDraw(CMD(DrawIndexedPrimitive,D3DPT_TRIANGLELIST,0,0,4,0,2));
    CMD(SetTexture,0,NULL);
    for(int i=-2;i<=1;i++) {
        float x=i*2.4f+1.2f;
        V a={x,-.99f,1,0},b={x+.04f,-.99f,1,0},c={x+.04f,-.99f,60,0},d={x,-.99f,60,0};
        face(a,b,c,0xffb288fa); face(a,c,d,0xffb288fa);
    }
    float x=target*2.4f,z=distance;
    for(int i=0;i<8;i++) {
        float t=tumble+i*.78539816f,u=t+.78539816f;
        V a={x+.76f*cosf(t),.22f,z+.76f*sinf(t),0},b={x+.76f*cosf(u),.22f,z+.76f*sinf(u),0};
        face(a,b,(V){x,1.3f,z,0},i%2?GOLD:0xffffef97);
        face(b,a,(V){x,-.65f,z,0},i%2?HOT:0xffff9b27);
    }
    for(int i=0;i<32;i++) {
        float t=i*.19634954f, u=t+.19634954f;
        V a={player+cosf(t),-.46f,5+sinf(t),0},b={player+cosf(u),-.46f,5+sinf(u),0};
        V c={b.x,-.8f,b.z,0},d={a.x,-.8f,a.z,0};
        face(a,b,c,ICE); face(a,c,d,0xff00bad5);
    }
    CMD(SetFVF,D3DFVF_XYZ|D3DFVF_DIFFUSE);
    CMD(SetRenderState,D3DRS_ZENABLE,TRUE);
    writeVB(objects,mesh,vn*sizeof(V),D3DLOCK_DISCARD);
    requireDraw(CMD(SetStreamSource,0,objects,0,sizeof(V)));
    requireDraw(CMD(DrawPrimitive,D3DPT_TRIANGLELIST,0,vn/3)); vn=0;
}
static void hud(void) {
    rect(20,19,258,24,INK);
    for(int i=0;i<10;i++) rect(26+25*i,25,21,12,i<points?GOLD:0xff40396a);
    for(int i=0;i<3;i++) rect(700+27*i,22,19,19,i<lives?HOT:0xff40396a);
    if(phase!=1) {
        DWORD c=phase==3?HOT:phase==4?GOLD:ICE;
        rect(330,167,140,122,INK); rect(330,167,140,4,c);rect(330,285,140,4,c);
        if(phase==2) { rect(375,196,16,64,c);rect(409,196,16,64,c); }
        else for(int i=-30;i<=30;i++) rect(380,228+i,52-abs(i)*1.6f,1,c);
    }
    writeVB(overlay,ui,pn*sizeof(Pixel),D3DLOCK_DISCARD);
    paint(overlay,pn); pn=0;
}
static void title(void) {
    char s[96]; snprintf(s,sizeof(s),"Sun Catcher - %d - lane %d",phase,lane+2);
    SetWindowTextA(window,s);
}
static LRESULT CALLBACK events(HWND h,UINT msg,WPARAM key,LPARAM l) {
    if(msg==WM_DESTROY) { PostQuitMessage(0); return 0; }
    if(msg==WM_KEYDOWN && !(l & (1L<<30))) {
        if(key==VK_ESCAPE) PostQuitMessage(0);
        if(key==VK_SPACE || key==VK_RETURN) {
            if(phase==1) phase=2;
            else if(phase==2) phase=1;
            else { phase=1; player=lane=points=serial=0; lives=3; target=1; distance=27; }
        } else if(key==VK_RIGHT && lane<1) lane++;
        else if(key==VK_LEFT && lane>-1) lane--;
        title();return 0;
    }
    return DefWindowProcA(h,msg,key,l);
}
int WINAPI WinMain(HINSTANCE h,HINSTANCE prev,LPSTR args,int show) {
    (void)prev;(void)args;(void)show;
    WNDCLASSA wc={0};wc.hInstance=h;wc.lpfnWndProc=events;wc.lpszClassName="SunCatcher";
    RegisterClassA(&wc);
    window=CreateWindowA(wc.lpszClassName,"Sun Catcher",WS_POPUP|WS_VISIBLE,0,0,
        GetSystemMetrics(SM_CXSCREEN),GetSystemMetrics(SM_CYSCREEN),NULL,NULL,h,NULL);
    IDirect3D9 *api=Direct3DCreate9(D3D_SDK_VERSION);
    if(!window || !api) return 1;
    D3DPRESENT_PARAMETERS p={0}; p.Windowed=TRUE;p.hDeviceWindow=window;p.SwapEffect=D3DSWAPEFFECT_DISCARD;
    p.BackBufferWidth=800;p.BackBufferHeight=480;p.BackBufferFormat=D3DFMT_X8R8G8B8;
    p.EnableAutoDepthStencil=TRUE;p.AutoDepthStencilFormat=D3DFMT_D16;
    if(FAILED(IDirect3D9_CreateDevice(api,0,D3DDEVTYPE_HAL,window,D3DCREATE_SOFTWARE_VERTEXPROCESSING,&p,&dev))) return 2;
    if(!makeRoad()) return 3;
    geometry();
    D3DMATRIX view={.m={{1,0,0,0},{0,1,0,0},{0,0,1,0},{0,-1.2f,0,1}}};
    D3DMATRIX proj={.m={{1,0,0,0},{0,1.6667f,0,0},{0,0,1.01f,1},{0,0,-.51f,0}}};
    CMD(SetTransform,D3DTS_VIEW,&view); CMD(SetTransform,D3DTS_PROJECTION,&proj);
    CMD(SetRenderState,D3DRS_LIGHTING,FALSE); CMD(SetRenderState,D3DRS_CULLMODE,D3DCULL_NONE);
    SetForegroundWindow(window); SetFocus(window);title();
    DWORD last=GetTickCount();
    for(;;) {
        MSG msg;
        while(PeekMessage(&msg,NULL,0,0,PM_REMOVE)) {
            if(msg.message==WM_QUIT) goto done;
            TranslateMessage(&msg);DispatchMessage(&msg);
        }
        DWORD now=GetTickCount();
        if(now-last<33) {Sleep(3);continue;}
        float dt=fminf(.08f,(now-last)*.001f);last=now;
        if(phase!=2) tumble+=dt*2;
        player+=(lane*2.4f-player)*fminf(1,dt*15);
        if(phase==1) {
            distance-=dt*(9+points*.65f);
            if(distance<=5) {
                if(fabsf(player-target*2.4f)<.95f) points++;else lives--;
                serial++; target=(int)((serial*17u ^ serial*serial*5u)%3)-1;
                distance=27;
                if(points==10 || !lives) {phase=lives?4:3;title();}
            }
        }
        CMD(Clear,0,NULL,D3DCLEAR_TARGET|D3DCLEAR_ZBUFFER,INK,1,0);
        if(SUCCEEDED(IDirect3DDevice9_BeginScene(dev))) {
            paint(backdrop,skyCount);world();hud();IDirect3DDevice9_EndScene(dev);
            if(FAILED(CMD(Present,NULL,NULL,NULL,NULL))) break;
        }
    }
done:
    CMD(SetIndices,NULL); CMD(SetStreamSource,0,NULL,0,0);
    IDirect3DIndexBuffer9_Release(quads);
    IDirect3DVertexBuffer9_Release(backdrop);
    IDirect3DVertexBuffer9_Release(track);
    IDirect3DVertexBuffer9_Release(objects);
    IDirect3DVertexBuffer9_Release(overlay);
    IDirect3DTexture9_Release(road);
    IDirect3DDevice9_Release(dev); IDirect3D9_Release(api);return 0;
}
