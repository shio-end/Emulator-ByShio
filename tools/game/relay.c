// Night Relay. Standalone Windows Direct3D 9 game for Shio, rendered with fixed-function 3D.
#define COBJMACROS
#include <windows.h>
#include <d3d9.h>
#include <math.h>
#include <stdio.h>
#include <stdint.h>
#define DEV(f,...) IDirect3DDevice9_##f(device,__VA_ARGS__)
#define RGBX(x) (0xff000000u | (x))
#define CYAN 0x50f7ef
#define PINK 0xff386f
#define IVORY 0xfff6e7
#define DARK 0x100e29
#define WIDTH 640
#define HEIGHT 360
typedef unsigned int Color;
typedef struct {float x,y,z;} Point;
typedef struct {Point p; Color color;} Vertex;
typedef struct {float x,y,z,w; Color color;} Flat;
static Vertex mesh[16000];
static Flat overlay[30000];
static int nv,nf;
static IDirect3DDevice9 *device;
static HWND window;

// Optional renderer for the bundled game. One outstanding scene, no backlog.
// Layout shared with desktop.py. The reader acknowledges only after copying.
typedef struct {
    volatile LONG ready, interval;
    uint32_t skyCount, flatCount, meshCount;
    unsigned char payload[sizeof(mesh)+sizeof(overlay)];
} Scene;
static Scene *scene;
static int open_scene(void) {
    HANDLE file=CreateFileA("relay.map",GENERIC_READ|GENERIC_WRITE,
        FILE_SHARE_READ|FILE_SHARE_WRITE,NULL,OPEN_EXISTING,0,NULL);
    if(file==INVALID_HANDLE_VALUE) return 0;
    HANDLE mapping=CreateFileMappingA(file,NULL,PAGE_READWRITE,0,sizeof(Scene),NULL);
    CloseHandle(file);
    if(!mapping) return 0;
    scene=MapViewOfFile(mapping,FILE_MAP_ALL_ACCESS,0,0,sizeof(Scene));
    CloseHandle(mapping);
    return scene!=NULL;
}
static int state,lane,score,energy,lives,passed,best;
static float travel,xpos,shield,clock_s,flash;
enum {READY, RACING, PAUSED, OVER, WON};

static void tri(Point a,Point b,Point c,Color col) {
    mesh[nv++]=(Vertex){a,RGBX(col)}; mesh[nv++]=(Vertex){b,RGBX(col)}; mesh[nv++]=(Vertex){c,RGBX(col)};
}
static void quad(Point a,Point b,Point c,Point d,Color col) {
    tri(a,b,c,col); tri(c,d,a,col);
}
static void road(float left,float right,float z,float end,float height,Color color) {
    quad((Point){left,height,z},(Point){right,height,z},(Point){right,height,end},(Point){left,height,end},color);
}
static void box(float x,float y,float z,float r,float h,float depth,Color front,Color top,Color side) {
    Point a={x-r,y,z}, b={x+r,y,z}, c={x+r,y+h,z}, d={x-r,y+h,z};
    Point e={x-r,y,z+depth}, f={x+r,y,z+depth}, g={x+r,y+h,z+depth}, j={x-r,y+h,z+depth};
    quad(a,b,c,d,front); quad(a,d,j,e,side); quad(b,c,g,f,side); quad(d,c,g,j,top);
}
static void rect(int x,int y,int w,int h,Color c) {
    Color k=RGBX(c);
    Flat a={x,y,0,1,k}, b={x+w,y,0,1,k}, d={x,y+h,0,1,k}, e={x+w,y+h,0,1,k};
    overlay[nf++]=a; overlay[nf++]=b; overlay[nf++]=e;
    overlay[nf++]=e; overlay[nf++]=d; overlay[nf++]=a;
}
// 5 by 7 display lettering, one byte per row.
static const unsigned char glyphs[][7]={
{14,17,17,31,17,17,17},{30,17,17,30,17,17,30},{15,16,16,16,16,16,15},
{30,17,17,17,17,17,30},{31,16,16,30,16,16,31},{31,16,16,30,16,16,16},
{15,16,16,23,17,17,15},{17,17,17,31,17,17,17},{31,4,4,4,4,4,31},
{7,2,2,2,2,18,12},{17,18,20,24,20,18,17},{16,16,16,16,16,16,31},
{17,27,21,21,17,17,17},{17,25,25,21,19,19,17},{14,17,17,17,17,17,14},
{30,17,17,30,16,16,16},{14,17,17,17,21,18,13},{30,17,17,30,20,18,17},
{15,16,16,14,1,1,30},{31,4,4,4,4,4,4},{17,17,17,17,17,17,14},
{17,17,17,17,17,10,4},{17,17,17,21,21,21,10},{17,17,10,4,10,17,17},
{17,17,10,4,4,4,4},{31,1,2,4,8,16,31},
{14,17,19,21,25,17,14},{4,12,4,4,4,4,14},{30,1,1,14,16,16,31},
{30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},
{14,16,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},{14,17,17,15,1,1,14}
};
static void text(int x,int y,const char *s,int scale,Color color) {
    for(;*s;s++,x+=6*scale) {
        int i=(*s>='A' && *s<='Z')?*s-'A':((*s>='0' && *s<='9')?26+*s-'0':-1);
        if(i<0) continue;
        for(int row=0;row<7;row++) for(int j=0;j<5;j++)
            if(glyphs[i][row]&(16>>j)) rect(x+j*scale,y+row*scale,scale,scale,color);
    }
}
static void center(int y,const char *s,int size,Color col) {
    text(320-((int)strlen(s)*6-1)*size/2,y,s,size,col);
}
static void flat_pass(void) {
    if(scene) return;
    DEV(SetRenderState,D3DRS_ZENABLE,FALSE);
    DEV(SetFVF,D3DFVF_XYZRHW|D3DFVF_DIFFUSE);
    DEV(DrawPrimitiveUP,D3DPT_TRIANGLELIST,nf/3,overlay,sizeof(Flat));
    nf=0;
}
static int hazard(int i) {return (int)((i*7u ^ (i+5u)*31u) % 3)-1;}
static int gem(int i) {return ((hazard(i)+2+(i%2))%3)-1;}
static void sky(void) {
    for(int i=0;i<104;i++) rect(0,i*2,640,2,0x140e3a+(i*2<<16)+(i/2<<8)+i/2);
    for(int i=0;i<80;i++) rect(i*173%640,i*43%115,1+i%2,1,0xdfcbff);
    for(int i=-48;i<=48;i++) {
        if(i>0 && (i+3)%7<2) continue;
        int r=(int)sqrtf(48*48-i*i);
        rect(320-r,117+i,2*r,1,0xffd688-((i+48)<<8));
    }
    flat_pass();
}
static void world(void) {
    for(int side=-1;side<=1;side+=2) {
        for(int i=0;i<28;i++) {
            float z=1+i*4-fmodf(travel,4), x=side*(10+(i*7)%11);
            float h=(float)(4+(i*37+(int)(travel/4)*37)%13);
            Point a={x-side*4,-1,z}, b={x+side*4,-1,z}, c={x, h,z+6}, d={x,-1,z+11};
            tri(a,b,c,0x372059); tri(a,d,c,0x543072);
            box(side*4.35f,0,z,.055f,.65f,.12f,0xf450ab,IVORY,0xa72984);
        }
    }
    road(-100,100,1,115,-.12f,0x2b1a49);
    road(-4.5f,4.5f,1,115,0,0x13132f);
    for(int s=-1;s<=1;s+=2) {
        road(s*4.3f-.07f,s*4.3f+.07f,1,110,.018f,0xff5ac7);
        road(s*1.4f-.028f,s*1.4f+.028f,1,110,.02f,0x7672ce);
    }
    for(int i=0;i<27;i++) {
        float z=3+4*i-fmodf(travel,4);
        road(-4.2f,4.2f,z,z+.05f,.012f,0x373065);
    }
    for(int i=passed;i<passed+6 && i<36;i++) {
        float z=26+i*16-travel;
        float x=2.8f*hazard(i);
        box(x,.04f,z,1.03f,1.36f,1.2f,0x9c1748,PINK,0x640f39);
        for(int j=0;j<3;j++) box(x,.17f+.46f*j,z-.03f,1.03f,.14f,.02f,0xff8476,0xffbeda,PINK);
        x=2.8f*gem(i);
        Point high={x,1.74f,z},low={x,.16f,z};
        for(int k=0;k<4;k++) {
            float a=clock_s*2+k*1.570796f;
            Point p={x+.57f*sinf(a),.95f,z+.57f*cosf(a)},q={x+.57f*cosf(a),.95f,z-.57f*sinf(a)};
            tri(p,q,high,k%2?CYAN:0xecfffa); tri(p,q,low,k%2?0x00b6d0:0x10e0ce);
        }
    }
    // A split-tail glider banking toward the selected lane.
    float x=xpos, y=.50f+.065f*sinf(clock_s*4), bank=(lane*2.8f-x)*.075f;
    Point nose={x,y+.18f,7.6f},cockpit={x,y+.65f,5.65f},tail={x,y,4.8f};
    for(int s=-1;s<=1;s+=2) {
        Point wing={x+1.05f*s,y-bank*s,4.6f}, fin={x+.65f*s,y+.5f-bank*s,4.8f};
        tri(wing,tail,nose,shield>0?CYAN:0xe0dafa); tri(wing,fin,nose,0x9c84ea);
        tri(fin,cockpit,nose,0x5f50c6); tri(tail,fin,cockpit,0x302661);
        tri(wing,fin,tail,shield>0?0xffe886:0x9e94fa);
        box(x+.46f*s,y+.03f,4.66f,.22f,.12f,.1f,CYAN,0x47e5fb,IVORY);
        tri((Point){x+.64f*s,y,4.69f},(Point){x+.28f*s,y,4.69f},
            (Point){x+.46f*s,y-.03f,4.08f+.11f*sinf(clock_s*23)},0x23c0ee);
    }
    if(scene) return;
    DEV(SetRenderState,D3DRS_ZENABLE,TRUE);
    DEV(SetFVF,D3DFVF_XYZ|D3DFVF_DIFFUSE);
    DEV(DrawPrimitiveUP,D3DPT_TRIANGLELIST,nv/3,mesh,sizeof(Vertex));
    nv=0;
}
static void hud(void) {
    char buf[56];
    if(state==RACING) {
        rect(12,10,150,35,DARK); snprintf(buf,sizeof(buf),"%05d",score); text(24,18,buf,3,IVORY);
        for(int i=0;i<3;i++) rect(120+i*11,21,7,15,i<lives?PINK:0x442045);
        rect(465,10,161,35,DARK); text(476,21,"PULSE",2,IVORY);
        for(int i=0;i<3;i++) rect(546+24*i,20,19,15,i<energy?CYAN:0x28475a);
        rect(183,24,260,5,0x282853); rect(183,24,260*passed/36,5,CYAN);
        if(flash>0 || shield>0) {
            Color col=flash>0?PINK:CYAN;
            rect(0,0,640,5,col); rect(0,355,640,5,col); rect(0,0,5,360,col); rect(635,0,5,360,col);
        }
    } else {
        const char *title=state==READY?"NIGHT RELAY":state==PAUSED?"PAUSED":state==WON?"FINISH":"SIGNAL LOST";
        center(20,"S H I O    A R C A D E",1,CYAN);
        center(45,title,7,DARK); center(41,title,7,IVORY);
        rect(115,293,410,54,DARK); rect(115,293,410,2,CYAN);
        center(304,state==READY?"SPACE TO START":state==PAUSED?"ENTER TO RESUME":"SPACE TO REPLAY",3,CYAN);
        if(state==READY) center(332,"LEFT   RIGHT     COLLECT CRYSTALS     DODGE RED",1,IVORY);
        else { snprintf(buf,sizeof(buf),"SCORE  %05d     BEST  %05d",score,best); center(332,buf,1,IVORY); }
    }
    flat_pass();
}
static void title(void) {
    char s[96];
    snprintf(s,sizeof(s),"Night Relay - %s - %s - lane %d",scene?"GLES":"D3D9",state==RACING?"Running":state==READY?"Ready":
        state==PAUSED?"Paused":state==WON?"Finish":"Over",lane+2);
    SetWindowTextA(window,s);
}
static void key(int k) {
    if(k==VK_ESCAPE) { PostQuitMessage(0); return; }
    if(state==PAUSED) { if(k==VK_RETURN) state=RACING; }
    else if(state!=RACING) {
        if(k==VK_SPACE || k==VK_RETURN) {
            state=RACING; travel=xpos=shield=flash=0; score=lane=passed=0; lives=energy=3;
        }
    } else if(k==VK_RETURN) state=PAUSED;
    else if((k==VK_LEFT || k=='A') && lane>-1) lane--;
    else if((k==VK_RIGHT || k=='D') && lane<1) lane++;
    else if(k==VK_SPACE && energy>0 && shield<=0) { energy--; shield=1.8f; }
    title();
}
static LRESULT CALLBACK events(HWND h,UINT m,WPARAM w,LPARAM l) {
    if(m==WM_DESTROY) { PostQuitMessage(0); return 0; }
    if(m==WM_KEYDOWN && !(l & (1L<<30))) { key((int)w); return 0; }
    if(m==WM_LBUTTONDOWN) { RECT r; GetClientRect(h,&r); int px=LOWORD(l)*3; key(state!=RACING?VK_SPACE:px<r.right?VK_LEFT:px>r.right*2?VK_RIGHT:VK_SPACE); return 0; }
    return DefWindowProcA(h,m,w,l);
}
static void update(float dt) {
    clock_s+=dt;
    if(state!=RACING) return;
    xpos+=(lane*2.8f-xpos)*fminf(1,dt*12);
    travel+=(9+.23f*passed)*dt;
    flash-=dt; shield-=dt;
    if(26+passed*16-travel<5.8f) {
        int where=(int)roundf(xpos/2.8f);
        if(hazard(passed)==where && shield<=0) { lives--; flash=.28f; }
        else if(gem(passed)==where) { score+=100; if(energy<3) energy++; }
        score+=10; passed++; if(score>best) best=score;
        if(!lives || passed==36) { state=lives?WON:OVER; title(); }
    }
}
int WINAPI WinMain(HINSTANCE h,HINSTANCE prev,LPSTR args,int show) {
    (void)prev; (void)args; (void)show;
    WNDCLASSA wc={0}; wc.lpfnWndProc=events; wc.hInstance=h; wc.lpszClassName="ShioRelay";
    RegisterClassA(&wc);
    int width=GetSystemMetrics(SM_CXSCREEN);
    if(width>960) width=960;
    window=CreateWindowA(wc.lpszClassName,"Night Relay",WS_POPUP|WS_VISIBLE,0,0,width,width*9/16,NULL,NULL,h,NULL);
    if(!window) return 2;
    IDirect3D9 *d=NULL;
    if(GetEnvironmentVariableA("SHIO_RELAY_GL",NULL,0)) {
        if(!open_scene()) return 4;
    } else {
        d=Direct3DCreate9(D3D_SDK_VERSION);
        if(!d) return 2;
        D3DPRESENT_PARAMETERS pp={0};
        pp.Windowed=TRUE; pp.hDeviceWindow=window; pp.SwapEffect=D3DSWAPEFFECT_DISCARD;
        pp.BackBufferWidth=WIDTH; pp.BackBufferHeight=HEIGHT; pp.BackBufferFormat=D3DFMT_X8R8G8B8;
        pp.EnableAutoDepthStencil=TRUE; pp.AutoDepthStencilFormat=D3DFMT_D16;
        pp.PresentationInterval=D3DPRESENT_INTERVAL_IMMEDIATE;
        if(FAILED(IDirect3D9_CreateDevice(d,0,D3DDEVTYPE_HAL,window,D3DCREATE_SOFTWARE_VERTEXPROCESSING,&pp,&device))) return 3;
        D3DMATRIX projection={0},view={0},worldmat={0};
        projection._11=.88f; projection._22=1.56444f; projection._33=1.004f;
        projection._34=1; projection._43=-.50f; projection._32=.20f;
        view._11=view._22=view._33=view._44=1; view._42=-2.9f;
        worldmat._11=worldmat._22=worldmat._33=worldmat._44=1;
        DEV(SetTransform,D3DTS_PROJECTION,&projection); DEV(SetTransform,D3DTS_VIEW,&view);
        DEV(SetTransform,D3DTS_WORLD,&worldmat); DEV(SetRenderState,D3DRS_LIGHTING,FALSE);
        DEV(SetRenderState,D3DRS_CULLMODE,D3DCULL_NONE);
        DEV(SetTextureStageState,0,D3DTSS_COLOROP,D3DTOP_SELECTARG1);
        DEV(SetTextureStageState,0,D3DTSS_COLORARG1,D3DTA_DIFFUSE);
    }
    SetForegroundWindow(window); SetFocus(window);
    DWORD interval=GetEnvironmentVariableA("SHIO_ECO",NULL,0)?50:33;
    DWORD last=GetTickCount(); int first=1;
    for(;;) {
        MSG msg;
        while(PeekMessage(&msg,NULL,0,0,PM_REMOVE)) {
            if(msg.message==WM_QUIT) goto finish;
            TranslateMessage(&msg); DispatchMessage(&msg);
        }
        DWORD now=GetTickCount();
        if(scene) {
            if(InterlockedCompareExchange(&scene->ready,0,0)) {
                MsgWaitForMultipleObjects(0,NULL,FALSE,8,QS_ALLINPUT);
                continue;
            }
            LONG ms=scene->interval;
            if(ms>=16 && ms<=150) interval=(DWORD)ms;
        }
        DWORD target=state==PAUSED?200:interval;
        if(now-last<target) {
            MsgWaitForMultipleObjects(0,NULL,FALSE,target-(now-last),QS_ALLINPUT);
            continue;
        }
        update(fminf(.08f,(now-last)/1000.f)); last=now;
        if(scene) {
            nf=nv=0; sky(); scene->skyCount=nf; world(); hud();
            scene->flatCount=nf; scene->meshCount=nv;
            memcpy(scene->payload,overlay,nf*sizeof(Flat));
            memcpy(scene->payload+nf*sizeof(Flat),mesh,nv*sizeof(Vertex));
            InterlockedExchange(&scene->ready,1);
            if(first) { title(); first=0; }
            continue;
        }
        DEV(Clear,0,NULL,D3DCLEAR_TARGET|D3DCLEAR_ZBUFFER,RGBX(DARK),1,0);
        if(SUCCEEDED(IDirect3DDevice9_BeginScene(device))) {
            sky(); world(); hud(); IDirect3DDevice9_EndScene(device);
            if(SUCCEEDED(DEV(Present,NULL,NULL,NULL,NULL)) && first) { title(); first=0; }
        }
    }
finish:
    if(scene) { UnmapViewOfFile(scene); return 0; }
    IDirect3DDevice9_Release(device); IDirect3D9_Release(d); return 0;
}
