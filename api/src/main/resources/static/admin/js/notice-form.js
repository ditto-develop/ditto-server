// 시스템 공지 폼. 직접 입력을 골랐을 때만 입력칸을 보이고, 고른 곳을 미리 보여 주며, 보내기 전에 확인받는다.
(() => {
    const form = document.querySelector('form[data-notice-form]');
    if (!form) return;

    const CUSTOM_OPTION = 'CUSTOM';
    const optionSelect = form.elements.namedItem('linkOption');
    const customInput = form.elements.namedItem('customLink');
    const customField = form.querySelector('[data-custom-link-field]');
    const preview = form.querySelector('[data-link-preview]');
    const previewText = form.querySelector('[data-link-preview-text]');
    const previewOpen = form.querySelector('[data-link-preview-open]');

    const isCustom = () => optionSelect.value === CUSTOM_OPTION;

    const currentSelection = () => {
        const option = optionSelect.selectedOptions[0];
        if (isCustom()) return { label: '', link: customInput.value };
        return { label: option?.value ? option.text : '', link: option?.dataset.link ?? '' };
    };

    const syncPreview = () => {
        const selection = currentSelection();
        const link = selection.link.trim();
        preview.hidden = link === '';
        previewText.textContent = NoticeFormCalc.destinationOf(selection);
        previewOpen.hidden = !NoticeFormCalc.isExternal(link);
        if (!previewOpen.hidden) previewOpen.href = link;
    };

    const syncForm = () => {
        customField.hidden = !isCustom();
        // 숨긴 칸도 형식 검사에 걸려 보내기가 조용히 막히므로 끈다. 꺼진 칸은 전송도 안 된다.
        customInput.disabled = !isCustom();
        customInput.required = isCustom();
        syncPreview();
    };

    optionSelect.addEventListener('change', syncForm);
    customInput.addEventListener('input', syncPreview);
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (!form.reportValidity()) return;
        if (confirm(NoticeFormCalc.confirmMessageOf(currentSelection()))) form.submit();
    });
    syncForm();
    // 뒤로 가기로 돌아오면 브라우저가 전에 고른 값을 되살릴 수 있다.
    window.addEventListener('pageshow', syncForm);
})();
