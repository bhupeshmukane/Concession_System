import api from './api';

// SecurityConfig now requires a valid Bearer token for BOTH "/api/**" and
// "/uploads/**" (student documents are no longer publicly viewable - see
// SecurityConfig's class-level comment). A plain <a href>/window.open to
// either of those URLs no longer works: the browser sends no Authorization
// header on a bare navigation, so the request is rejected with 401 before
// the file is ever returned.
//
// This helper fetches the bytes through the shared `api` axios instance
// (whose request interceptor already attaches "Authorization: Bearer
// <token>" - see api.js) and hands the browser a local blob: URL to open
// instead, which is unauthenticated to the browser but was retrieved with
// full auth server-side.

// Base host without the trailing "/api" - "/uploads/**" is served by
// WebConfig at the API host's root, not under the "/api" prefix.
const API_ROOT = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8181/api')
  .replace(/\/api\/?$/, '');

async function openBlobInNewTab(blob) {
  const url = window.URL.createObjectURL(blob);
  // Give the tab time to actually open before the object URL could be
  // revoked by a caller; the browser holds its own reference once loaded.
  window.open(url, '_blank');
  return url;
}

const fileService = {
  /**
   * Open a file served under the API prefix (e.g. an "/api/print/{id}"
   * PDF) in a new tab, with the Bearer token attached.
   */
  openApiFile: async (apiPath) => {
    const response = await api.get(apiPath, { responseType: 'blob' });
    return openBlobInNewTab(response.data);
  },

  /**
   * POST to an API endpoint expecting a binary (blob) response - used for
   * batch print - with the Bearer token attached, then open the result.
   */
  postForBlob: async (apiPath, body) => {
    const response = await api.post(apiPath, body, { responseType: 'blob' });
    return openBlobInNewTab(response.data);
  },

  /**
   * Open a document stored under "/uploads/**" (Aadhar card, caste
   * certificate, previous pass, etc). `relativePath` is whatever the
   * backend stored on the Application record (e.g.
   * "uploads/aadhar-cards/xxx.jpeg").
   */
  openStaticFile: async (relativePath) => {
    if (!relativePath) {
      throw new Error('No file path provided');
    }

    const path = relativePath.startsWith('/') ? relativePath : `/${relativePath}`;
    const token = localStorage.getItem('accessToken');

    const response = await fetch(`${API_ROOT}${path}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });

    if (!response.ok) {
      throw new Error(
        response.status === 401 || response.status === 403
          ? 'You are not authorized to view this document'
          : 'Unable to load document'
      );
    }

    const blob = await response.blob();
    return openBlobInNewTab(blob);
  },
};

export default fileService;
