// 회원 관리에서 권한을 바꾸기 전에 띄울 확인 문구.
const MemberRoleCalc = (() => {
    const ADMIN_ROLE = 'ADMIN';

    const confirmMessageOf = ({ nickname, memberId, isDummy, currentRoleLabel, selectedRole, selectedRoleLabel }) => {
        const memberKind = isDummy ? '더미' : '실회원';
        return [
            `${nickname} (#${memberId}, ${memberKind})의 권한을 ${currentRoleLabel} → ${selectedRoleLabel}(으)로 바꿉니다.`,
            selectedRole === ADMIN_ROLE && '이 계정으로 어드민에 로그인할 수 있게 됩니다.',
            '계속할까요?',
        ].filter(Boolean).join('\n');
    };

    return { confirmMessageOf };
})();

if (typeof module !== 'undefined') module.exports = MemberRoleCalc;
