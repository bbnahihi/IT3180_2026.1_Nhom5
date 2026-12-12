import { Container } from '@cloudflare/containers';
import { serve } from './proxy.js';

export class BlueMoon extends Container {
  defaultPort = 8090;
  sleepAfter = '35m';
  envVars = {
    BLUEMOON_PROFILE: 'demo',
    BLUEMOON_WEB_DEMO_OTP: 'true',
    BLUEMOON_WEB_BIND: '0.0.0.0',
    BLUEMOON_WEB_ORIGIN: this.env.BLUEMOON_WEB_ORIGIN,
    BLUEMOON_DB_URL: this.env.BLUEMOON_DB_URL + '&connectionTimeZone=Asia/Ho_Chi_Minh&connectTimeout=5000&socketTimeout=30000',
    BLUEMOON_DB_USER: this.env.BLUEMOON_DB_USER,
    BLUEMOON_DB_PASSWORD: this.env.BLUEMOON_DB_PASSWORD
  };

  fetch(request) {
    return this.containerFetch(request, this.defaultPort);
  }
}

export default { fetch: serve };
