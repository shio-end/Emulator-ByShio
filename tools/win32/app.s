# Win64 ABI. Both apps use a standard modal dialog with no C runtime.
.intel_syntax noprefix
.text
.global start
start:
    sub rsp, 40
    xor ecx, ecx
    call [rip + __imp_GetModuleHandleW]
    mov rcx, rax
    lea rdx, [rip + template]
    xor r8d, r8d
    lea r9, [rip + callback]
    mov QWORD PTR [rsp+32], 0
    call [rip + __imp_DialogBoxIndirectParamW]
    mov ecx, eax
    call [rip + __imp_ExitProcess]

callback:
    cmp edx, 0x110          # WM_INITDIALOG
    je handled
    cmp edx, 0x111          # WM_COMMAND
    jne ignored
    cmp r8d, 2             # IDCANCEL
    je close
    cmp r8d, 201
    je operate
.ifdef Calc
    cmp r8d, 202
    je operate
    cmp r8d, 203
    je operate
    cmp r8d, 204
    je operate
.endif
ignored:
    xor eax, eax
    ret
handled:
    mov eax, 1
    ret
close:
    sub rsp, 40
    xor edx, edx
    call [rip + __imp_EndDialog]
    add rsp, 40
    jmp handled

operate:
    push rbx
    push rsi
    push rdi
    sub rsp, 48
    mov rbx, rcx
    mov esi, r8d
    mov edx, 101
.ifdef Notes
    call [rip + __imp_GetDlgItem]
    mov rcx, rax
    call [rip + __imp_GetWindowTextLengthW]
.else
    lea r8, [rsp+32]
    mov r9d, 1
    call [rip + __imp_GetDlgItemInt]
    cmp DWORD PTR [rsp+32], 0
    je invalid
    mov edi, eax
    mov rcx, rbx
    mov edx, 102
    lea r8, [rsp+32]
    mov r9d, 1
    call [rip + __imp_GetDlgItemInt]
    cmp DWORD PTR [rsp+32], 0
    je invalid
    mov ecx, eax
    mov eax, edi
    cmp esi, 201
    je plus
    cmp esi, 202
    je minus
    cmp esi, 203
    je multiply
    test ecx, ecx
    jz invalid
    cmp eax, 0x80000000
    jne divide
    cmp ecx, -1
    je invalid
divide:
    cdq
    idiv ecx
    jmp display
plus:
    add eax, ecx
    jo invalid
    jmp display
minus:
    sub eax, ecx
    jo invalid
    jmp display
multiply:
    imul eax, ecx
    jo invalid
.endif
display:
    mov r8d, eax
    mov rcx, rbx
    mov edx, 103
    mov r9d, 1
    call [rip + __imp_SetDlgItemInt]
    jmp done
.ifdef Calc
invalid:
    mov rcx, rbx
    mov edx, 103
    lea r8, [rip + error_text]
    call [rip + __imp_SetDlgItemTextW]
    mov ecx, 16
    call [rip + __imp_MessageBeep]
.endif
done:
    add rsp, 48
    pop rdi
    pop rsi
    pop rbx
    jmp handled
.section .rdata,"dr"
.balign 4
template:
    .incbin "dialog.bin"
error_text:
    .incbin "error.bin"
