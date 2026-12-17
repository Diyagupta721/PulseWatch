// Run:  k6 run loadtest/k6.js        (start the app with RATE_LIMIT=1000000 so one machine is not throttled)
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '20s', target: 50 },
    { duration: '40s', target: 200 },
    { duration: '20s', target: 0 },
  ],
  thresholds: { http_req_duration: ['p(95)<500'], http_req_failed: ['rate<0.01'] },
};

const BASE = __ENV.BASE || 'http://localhost:8080';

export function setup() {
  const email = 'load' + Date.now() + '@test.com';
  const r = http.post(BASE + '/api/auth/register',
    JSON.stringify({ name: 'Load', email: email, password: 'secret123' }),
    { headers: { 'Content-Type': 'application/json' } });
  return { token: r.json('token') };
}

export default function (data) {
  const h = { headers: { Authorization: 'Bearer ' + data.token } };
  check(http.get(BASE + '/api/monitors', h), { 'monitors 200': (r) => r.status === 200 });
  check(http.get(BASE + '/api/incidents', h), { 'incidents 200': (r) => r.status === 200 });
  sleep(1);
}
