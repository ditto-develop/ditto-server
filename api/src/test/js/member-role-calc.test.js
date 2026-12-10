const { describe, test } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

const MemberRoleCalc = require(path.join(__dirname, '../../main/resources/static/admin/js/member-role-calc.js'));

const roleChange = {
    nickname: '홍길동',
    memberId: '5',
    isDummy: false,
    currentRoleLabel: '일반 회원',
    selectedRole: 'ADMIN',
    selectedRoleLabel: '관리자',
};

describe('confirmMessageOf', () => {
    test('관리자로 올리면 어드민 로그인 안내를 붙인다', () => {
        assert.equal(
            MemberRoleCalc.confirmMessageOf(roleChange),
            '홍길동 (#5, 실회원)의 권한을 일반 회원 → 관리자(으)로 바꿉니다.\n이 계정으로 어드민에 로그인할 수 있게 됩니다.\n계속할까요?',
        );
    });

    test('일반 회원으로 내리면 로그인 안내가 없다', () => {
        const message = MemberRoleCalc.confirmMessageOf({
            ...roleChange,
            currentRoleLabel: '관리자',
            selectedRole: 'USER',
            selectedRoleLabel: '일반 회원',
        });

        assert.equal(message, '홍길동 (#5, 실회원)의 권한을 관리자 → 일반 회원(으)로 바꿉니다.\n계속할까요?');
    });

    test('더미 회원은 더미라고 적는다', () => {
        const message = MemberRoleCalc.confirmMessageOf({ ...roleChange, nickname: 'dummy-a', isDummy: true });

        assert.match(message, /^dummy-a \(#5, 더미\)/);
    });
});
