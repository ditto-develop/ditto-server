// 회원 관리의 권한 바꾸기 폼. 현재 권한과 다른 값을 골랐을 때만 바꾸기 버튼을 켜고, 보내기 전에 확인받는다.
(() => {
    const forms = Array.from(document.querySelectorAll('form[data-role-change]'));
    if (forms.length === 0) return;

    const roleSelectOf = (form) => form.elements.namedItem('role');
    const labelOf = (select, role) => Array.from(select.options).find((option) => option.value === role).text;

    const syncSubmitButton = (form) => {
        form.querySelector('button[type="submit"]').disabled = roleSelectOf(form).value === form.dataset.currentRole;
    };

    const confirmRoleChange = (form) => {
        const select = roleSelectOf(form);
        return confirm(MemberRoleCalc.confirmMessageOf({
            nickname: form.dataset.nickname,
            memberId: form.dataset.memberId,
            isDummy: form.dataset.dummy === 'true',
            currentRoleLabel: labelOf(select, form.dataset.currentRole),
            selectedRole: select.value,
            selectedRoleLabel: labelOf(select, select.value),
        }));
    };

    forms.forEach((form) => {
        roleSelectOf(form).addEventListener('change', () => syncSubmitButton(form));
        // 먼저 막고 확인받은 뒤에만 보낸다. 확인 문구를 만들다 오류가 나도 그냥 제출되지 않게.
        form.addEventListener('submit', (event) => {
            event.preventDefault();
            if (confirmRoleChange(form)) form.submit();
        });
        syncSubmitButton(form);
    });
    // 뒤로 가기로 돌아오면 브라우저가 전에 고른 값을 되살릴 수 있다.
    window.addEventListener('pageshow', () => forms.forEach(syncSubmitButton));
})();
