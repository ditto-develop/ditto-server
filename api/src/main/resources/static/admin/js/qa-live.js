// QA 콘솔·방 화면 공용. [data-qa-live] 영역을 같은 주소의 HTML 로 주기적으로 갈아 끼우고, 비동기 폼([data-qa-async])을 보낸다.
// 서버는 일반 폼 POST → 리다이렉트로 답하므로 fetch 가 따라간 화면 HTML 에서 같은 id 영역을 골라 바꾼다.
(() => {
    const POLL_INTERVAL_MS = 3000;
    const NEAR_BOTTOM_PX = 40;
    const LOGIN_PATH = '/admin/login';
    const CONSOLE_PATH = '/admin/qa';
    const LIVE_TEXT = `${POLL_INTERVAL_MS / 1000}초마다 자동 갱신`;
    // 가로로 미는 표 상자. 그룹처럼 늘고 줄 수 있는 상자는 data-scroll-key 로 짝을 찾는다.
    const TABLE_SCROLL_BOX = '.tbl-scroll';
    // 표를 만진 뒤 그 영역 갱신을 미루는 시간.
    const TABLE_TOUCH_HOLD_MS = 1500;
    // 알림 슬롯이 속한 영역. 자동 갱신 영역이거나, 갈아 끼우지 않아 입력이 남는 신고 카드다.
    const ALERT_SCOPE = '[data-qa-live], [data-qa-alert-scope]';
    // 새로고침하면 쓰던 메시지가 사라지니 자동 갱신으로 확인하게 한다.
    const CHECK_ON_AUTO_REFRESH = '몇 초 뒤 자동 갱신된 화면에서 반영됐는지 확인하세요.';

    // 제출이 끝날 때마다 올린다. 그 전에 출발한 폴링 응답은 낡은 화면이라 버린다.
    let submitGeneration = 0;
    let submitting = false;
    let polling = false;
    let qaToolsOff = false;
    let touchedTableRegion = null;
    let tableTouchedAt = 0;

    const timeline = () => document.getElementById('qa-timeline');

    function isNearBottom(element) {
        return element.scrollHeight - element.scrollTop - element.clientHeight < NEAR_BOTTOM_PX;
    }

    function scrollTimelineToBottom() {
        const element = timeline();
        if (element) element.scrollTop = element.scrollHeight;
    }

    function showLiveState(text, healthy) {
        const state = document.getElementById('qa-live-state');
        if (!state) return;
        state.textContent = text;
        state.classList.toggle('stopped', !healthy);
    }

    function showError(message) {
        const alerts = document.getElementById('qa-alerts');
        if (!alerts) return;
        alerts.innerHTML = '';
        const alert = document.createElement('div');
        alert.className = 'alert error';
        alert.textContent = message;
        alerts.appendChild(alert);
    }

    // 알림 칸이 없는 영역(멤버·투표 등)에서 낸 것이면 맨 위 알림이 보이게 올린다.
    function showSubmitError(message, submittedAlertScope) {
        showError(message);
        showInlineAlerts(submittedAlertScope?.id);
        if (submittedAlertScope?.querySelector('[data-qa-inline-alerts]')) return;
        document.getElementById('qa-alerts')?.scrollIntoView({ block: 'nearest' });
    }

    // 같은 이름의 칸이 폼마다 반복되는 영역(평가)은 폼 id 로 짝을 찾는다. id 가 없는 폼은 select 만 이름으로 찾는다.
    function replacementOf(field, next) {
        const formId = field.form?.id;
        if (formId) return next.querySelector(`#${CSS.escape(formId)} [name="${field.name}"]`);
        return field.tagName === 'SELECT' ? next.querySelector(`select[name="${field.name}"]`) : null;
    }

    // 고르던 더미(select)와 쓰던 코멘트는 갈아 끼운 뒤에도 그대로 둔다. 남은 선택지에 없으면 첫 항목으로 돌아간다.
    function keepFieldValues(current, next) {
        current.querySelectorAll('select[name], input[type="text"][name]').forEach((field) => {
            const replacement = replacementOf(field, next);
            if (!replacement) return;
            if (field.tagName === 'SELECT' && ![...replacement.options].some((option) => option.value === field.value)) return;
            replacement.value = field.value;
        });
    }

    // 영역 안에 띄운 결과 알림은 다음 제출 전까지 남긴다.
    function keepInlineAlerts(current, next) {
        const slot = current.querySelector('[data-qa-inline-alerts]');
        const nextSlot = next.querySelector('[data-qa-inline-alerts]');
        if (slot && nextSlot) nextSlot.replaceChildren(...slot.childNodes);
    }

    // 다음 제출 전까지 남는 지난 결과는 직접 닫을 수 있게 한다.
    function addCloseButtons(slot) {
        slot.querySelectorAll('.alert').forEach((alert) => {
            const closeButton = document.createElement('button');
            closeButton.type = 'button';
            closeButton.className = 'alert-close';
            closeButton.setAttribute('aria-label', '알림 닫기');
            closeButton.textContent = '×';
            alert.prepend(closeButton);
        });
    }

    // 결과 알림은 맨 위에 뜨는데, 화면 아래쪽에서 낸 것이면 보이지 않으니 그 영역 안에도 띄운다.
    // 다른 영역에서 낸 뒤에는 지난 결과가 남지 않게 비운다. 영역은 이미 갈아 끼워져 id 로 다시 찾는다.
    function showInlineAlerts(submittedScopeId) {
        const alerts = [...(document.getElementById('qa-alerts')?.children ?? [])];
        document.querySelectorAll('[data-qa-inline-alerts]').forEach((slot) => {
            if (slot.closest(ALERT_SCOPE)?.id !== submittedScopeId) {
                slot.replaceChildren();
                return;
            }
            slot.replaceChildren(...alerts.map((alert) => alert.cloneNode(true)));
            addCloseButtons(slot);
            slot.scrollIntoView({ block: 'nearest' });
        });
    }

    function clearAlerts() {
        document.querySelectorAll('#qa-alerts .alert').forEach((alert) => alert.remove());
        document.querySelectorAll('[data-qa-inline-alerts]').forEach((slot) => slot.replaceChildren());
    }

    // 일반 폼을 낼 때 잠근 버튼과 멈춘 갱신을 푼다.
    function unlockSubmittedForms() {
        submitting = false;
        document.querySelectorAll('form button:disabled').forEach((button) => { button.disabled = false; });
    }

    // 일반 폼 제출 뒤 돌아온 섹션(#personal 등)에도 결과 알림을 띄운다. 주소를 손으로 고친 깨진 해시는 무시한다.
    function showInlineAlertsOfHashSection() {
        if (!location.hash || !document.querySelector('#qa-alerts .alert')) return;
        try {
            showInlineAlerts(decodeURIComponent(location.hash.slice(1)));
        } catch (ignored) {
            // 자동 갱신은 계속 돌아야 한다.
        }
    }

    // 손대는 중인 영역(평가)은 갈아 끼우면 열린 선택지가 닫히고 커서가 사라지니 건너뛴다.
    // 제출 뒤 포커스가 돌아간 버튼은 손대는 중이 아니다. 그것까지 막으면 실패한 제출 뒤 영역이 계속 옛 화면으로 남는다.
    function isBeingEdited(region) {
        if (region.dataset.editing === 'true') return true;
        const active = document.activeElement;
        return region.hasAttribute('data-qa-hold-while-editing')
            && region.contains(active)
            && active.matches('input, select, textarea');
    }

    function markTableTouched(event) {
        const box = event.target.closest?.(TABLE_SCROLL_BOX);
        if (!box) return;
        touchedTableRegion = box.closest('[data-qa-live]');
        tableTouchedAt = Date.now();
    }

    function forgetTableTouch() {
        touchedTableRegion = null;
    }

    // 표를 미는 중에 갈아 끼우면 관성 스크롤이 끊기고 누르던 버튼이 사라진다.
    function isTableRecentlyTouched(region) {
        return region === touchedTableRegion && Date.now() - tableTouchedAt < TABLE_TOUCH_HOLD_MS;
    }

    function scrollKeyOf(box, index) {
        return box.dataset.scrollKey ?? `#${index}`;
    }

    // 표를 옆으로 밀어 둔 위치가 갱신마다 처음으로 돌아가지 않게 한다.
    function tableScrollLeftsOf(region) {
        const boxes = [...region.querySelectorAll(TABLE_SCROLL_BOX)];
        return new Map(boxes.map((box, index) => [scrollKeyOf(box, index), box.scrollLeft]));
    }

    // 붙이기 전의 요소는 스크롤 값을 받지 않아서 갈아 끼운 뒤에 되돌린다.
    function restoreTableScrollLefts(region, scrollLefts) {
        region.querySelectorAll(TABLE_SCROLL_BOX).forEach((box, index) => {
            box.scrollLeft = scrollLefts.get(scrollKeyOf(box, index)) ?? 0;
        });
    }

    // 체크를 고르던 영역(투표), 손대는 중인 영역(평가), 표를 만지던 영역은 건너뛴다. 방금 제출한 폼이 속한 영역만은 결과를 보여야 해서 바꾼다.
    // 스크롤을 올려 지난 대화를 보는 중이면 갱신이 바닥으로 끌어내리지 않는다.
    function swapLiveRegions(doc, submittedRegion = null) {
        const current = timeline();
        const stickToBottom = !current || isNearBottom(current);
        document.querySelectorAll('[data-qa-live]').forEach((region) => {
            if ((isBeingEdited(region) || isTableRecentlyTouched(region)) && region !== submittedRegion) return;
            const next = doc.getElementById(region.id);
            if (!next) return;
            keepFieldValues(region, next);
            keepInlineAlerts(region, next);
            const scrollLefts = tableScrollLeftsOf(region);
            region.replaceWith(next);
            restoreTableScrollLefts(next, scrollLefts);
        });
        if (stickToBottom) scrollTimelineToBottom();
    }

    function swapAlerts(doc) {
        const next = doc.getElementById('qa-alerts');
        const current = document.getElementById('qa-alerts');
        if (next && current) current.replaceWith(next);
    }

    function parse(html) {
        return new DOMParser().parseFromString(html, 'text/html');
    }

    function isLoggedOut(response) {
        return response.redirected && new URL(response.url).pathname.startsWith(LOGIN_PATH);
    }

    // QA 도구 스위치가 꺼지면 서버가 QA 경로 요청을 대시보드로 돌려보낸다.
    function isPushedOutOfConsole(response) {
        if (!response.redirected) return false;
        const path = new URL(response.url).pathname;
        return path !== CONSOLE_PATH && !path.startsWith(`${CONSOLE_PATH}/`);
    }

    function stopForQaToolsOff() {
        qaToolsOff = true;
        showLiveState('갱신 멈춤: 이 서버에서 QA 도구가 꺼졌습니다.', false);
    }

    async function refresh() {
        if (polling || submitting || qaToolsOff || document.hidden) return;
        polling = true;
        const startedGeneration = submitGeneration;
        try {
            const response = await fetch(window.location.pathname, { credentials: 'same-origin' });
            if (isLoggedOut(response)) {
                showLiveState('갱신 멈춤: 세션이 끝났습니다. 다시 로그인하세요.', false);
                return;
            }
            if (isPushedOutOfConsole(response)) {
                stopForQaToolsOff();
                return;
            }
            if (!response.ok) {
                showLiveState(`갱신 실패(${response.status}), 다시 시도 중`, false);
                return;
            }
            const html = await response.text();
            if (startedGeneration !== submitGeneration || submitting) return;
            swapLiveRegions(parse(html));
            const editing = document.querySelector('[data-qa-live][data-editing="true"]');
            showLiveState(editing ? `${LIVE_TEXT} (고르던 투표 영역은 제출 전까지 멈춤)` : LIVE_TEXT, true);
        } catch (ignored) {
            showLiveState('갱신 실패(네트워크), 다시 시도 중', false);
        } finally {
            polling = false;
        }
    }

    function fieldNamesIn(value) {
        return (value ?? '').split(' ').filter(Boolean);
    }

    // 빈 값 보기('회원 ID를 직접 넣으세요' 같은 안내)는 고른 값으로 치지 않는다.
    function chosenTextOf(form, name) {
        const field = form.elements[name];
        if (!field?.value) return null;
        if (field.tagName === 'SELECT') return field.selectedOptions?.[0]?.text ?? null;
        return `${field.dataset.confirmPrefix ?? ''}${field.value}`;
    }

    // 'typedMemberId|listedMemberId' 처럼 앞 칸이 비었으면 다음 칸을 쓴다.
    function firstChosenTextOf(form, alternatives) {
        return alternatives.split('|').map((name) => chosenTextOf(form, name)).find(Boolean) ?? null;
    }

    // 직접 넣은 값이 함께 있는 목록에 없으면(다른 회원 ID 를 잘못 친 경우 등) 한 번 더 알린다.
    function unlistedWarningsOf(form) {
        return [...form.elements]
            .filter((field) => field.dataset?.confirmUnlistedIn && field.value)
            .filter((field) => {
                const list = form.elements[field.dataset.confirmUnlistedIn];
                return list && ![...list.options].some((option) => option.value === field.value);
            })
            .map((field) => field.dataset.confirmUnlisted);
    }

    function checkedFlagLabelsOf(form) {
        return fieldNamesIn(form.dataset.confirmFlags)
            .map((name) => form.elements[name])
            .filter((field) => field?.checked)
            .map((field) => field.dataset.confirmLabel);
    }

    // 확인 창에 고른 값(일괄 평가의 재매칭 의사, 신고자와 대상), 대상 경고, 체크한 선택을 함께 보여
    // 실수로 누른 것을 알아차리게 한다.
    function withConfirmDetails(form, message) {
        if (!message) return message;
        const chosen = fieldNamesIn(form.dataset.confirmChoice).map((names) => firstChosenTextOf(form, names));
        const details = [chosen.filter(Boolean).join(' → '), ...unlistedWarningsOf(form), ...checkedFlagLabelsOf(form)];
        return [message, ...details].filter(Boolean).join('\n');
    }

    // 성공한 뒤 다음 신고에 그대로 실리면 안 되는 칸(차단·상세)을 비운다. 거부되면 고쳐 다시 내게 남긴다.
    function resetFieldsAfterSuccess(form, failed) {
        if (failed) return;
        fieldNamesIn(form.dataset.resetOnSuccess).forEach((name) => {
            const field = form.elements[name];
            if (!field) return;
            if (field.type === 'checkbox') field.checked = false;
            else field.value = '';
        });
    }

    function setButtonsDisabled(form, disabled) {
        form.querySelectorAll('button').forEach((button) => { button.disabled = disabled; });
    }

    // 실패하면 친 메시지를 지우지 않는다. 빠른 입력은 입력창을 쓰지 않았으니 본문은 두고 답장 번호만 비운다.
    // 번호가 남으면 다음에 친 메시지가 답장으로 나간다.
    function clearComposerIfSent(form, submitter, failed) {
        if (form.id !== 'qa-composer' || failed) return;
        form.elements.parentMessageId.value = '';
        if (submitter?.name === 'preset') return;
        form.elements.content.value = '';
        form.elements.content.focus();
    }

    // scroll 이벤트는 갱신이 위치를 되돌릴 때도 나서 사람이 만진 것만 받는다.
    document.addEventListener('pointerdown', markTableTouched);
    document.addEventListener('touchmove', markTableTouched, { passive: true });
    document.addEventListener('wheel', markTableTouched, { passive: true });

    document.addEventListener('click', (event) => {
        event.target.closest('.alert-close')?.closest('.alert')?.remove();
    });

    // 뒤로 가기로 캐시에서 되살아난 화면에는 지난 결과 알림과 제출 때 잠근 버튼이 그대로 남아 있다.
    window.addEventListener('pageshow', (event) => {
        if (!event.persisted) return;
        clearAlerts();
        unlockSubmittedForms();
    });

    // 체크를 모두 풀면 고르던 것이 없으니 다시 갱신한다.
    document.addEventListener('change', (event) => {
        if (!event.target.matches('input[type="checkbox"], input[type="radio"]')) return;
        const region = event.target.closest('[data-qa-live]');
        if (!region) return;
        const anyChecked = region.querySelector('input[type="checkbox"]:checked, input[type="radio"]:checked') !== null;
        if (anyChecked) region.dataset.editing = 'true';
        else delete region.dataset.editing;
    });

    // 버튼마다 다른 엔드포인트(formaction)와 확인 문구(data-confirm)를 둘 수 있다.
    document.addEventListener('submit', async (event) => {
        const form = event.target;
        // 제출 결과는 표를 만지던 영역에도 바로 보여야 한다.
        forgetTableTouch();
        // 일반 폼은 곧 페이지가 바뀐다. 그 사이 폴링이 영역을 갈아 끼우면 잠근 버튼이 되살아나고 결과 알림을 가로챌 수 있다.
        // 확인 창에서 취소한 제출(qa-forms.js 가 먼저 막는다)은 그대로 둔다.
        if (!form.matches('form[data-qa-async]')) {
            if (!event.defaultPrevented) submitting = true;
            return;
        }
        event.preventDefault();
        const submitter = event.submitter;
        const confirmMessage = withConfirmDetails(form, submitter?.dataset.confirm || form.dataset.confirm);
        if (confirmMessage && !window.confirm(confirmMessage)) return;

        const body = new FormData(form, submitter);
        const action = submitter?.hasAttribute('formaction') ? submitter.formAction : form.action;
        const submittedLiveRegion = form.closest('[data-qa-live]');
        const submittedAlertScope = form.closest(ALERT_SCOPE);
        submitting = true;
        setButtonsDisabled(form, true);
        try {
            const response = await fetch(action, { method: 'POST', body, credentials: 'same-origin' });
            if (isLoggedOut(response)) {
                showSubmitError('세션이 끝나 요청이 처리되지 않았습니다. 다시 로그인하세요.', submittedAlertScope);
                return;
            }
            if (isPushedOutOfConsole(response)) {
                stopForQaToolsOff();
                showSubmitError('이 서버에서 QA 도구가 꺼져 요청이 처리되지 않았습니다.', submittedAlertScope);
                return;
            }
            const doc = parse(await response.text());
            // CSRF 거부(403)나 서버 오류 JSON 처럼 화면이 아닌 응답은 결과를 알 수 없다.
            if (!response.ok || doc.getElementById('qa-alerts') === null) {
                showSubmitError(`요청이 처리됐는지 확인하지 못했습니다(${response.status}). ${CHECK_ON_AUTO_REFRESH}`, submittedAlertScope);
                return;
            }
            // 갈아 끼우면 노드가 응답 문서에서 빠져나오므로 오류 여부는 그 전에 본다.
            const failed = doc.querySelector('#qa-alerts .alert.error') !== null;
            swapAlerts(doc);
            swapLiveRegions(doc, submittedLiveRegion);
            showInlineAlerts(submittedAlertScope?.id);
            clearComposerIfSent(form, submitter, failed);
            resetFieldsAfterSuccess(form, failed);
            if (form.id === 'qa-composer') scrollTimelineToBottom();
        } catch (ignored) {
            showSubmitError(`네트워크 오류로 요청 결과를 확인하지 못했습니다. ${CHECK_ON_AUTO_REFRESH}`, submittedAlertScope);
        } finally {
            submitGeneration += 1;
            submitting = false;
            setButtonsDisabled(form, false);
            // 잠근 버튼에서 포커스가 빠져 키보드로 쓰던 사람이 처음부터 다시 탭하지 않게 되돌린다.
            if (document.activeElement === document.body && submitter?.isConnected) submitter.focus();
        }
    });

    showLiveState(LIVE_TEXT, true);
    showInlineAlertsOfHashSection();
    scrollTimelineToBottom();
    window.setInterval(refresh, POLL_INTERVAL_MS);
})();
