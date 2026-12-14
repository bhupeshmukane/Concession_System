import api from './api';

const authService = {

  // =========================
  // STUDENT - Request OTP
  // =========================
  requestStudentOtp: async (studentId, dob) => {
    const response = await api.post(
      '/auth/student/request-otp',
      { studentId, dob }
    );

    return response.data.data;
  },

  // =========================
  // STUDENT - Verify OTP
  // =========================
  verifyStudentOtp: async (studentId, otp) => {
    const response = await api.post(
      '/auth/student/verify-otp',
      { studentId, otp }
    );

    // Unwrap ApiResponseDTO -> LoginResponseDTO: { accessToken, expiresIn, role, student }
    return response.data.data;
  },

  // =========================
  // STAFF LOGIN
  // =========================
  staffLogin: async (email, password) => {
    const response = await api.post(
      '/auth/staff/login',
      { email, password }
    );

    // Unwrap ApiResponseDTO -> LoginResponseDTO: { accessToken, expiresIn, role, staff }
    return response.data.data;
  },

  // =========================
  // GET CURRENT SESSION USER (derived from the Bearer token)
  // =========================
  getCurrentUser: async () => {
    const response = await api.get('/auth/me');

    // Unwrap ApiResponseDTO -> LoginResponseDTO: { role, student, staff }
    return response.data.data;
  },

  // =========================
  // LOGOUT
  // =========================
  logout: async () => {
    try {
      await api.post('/auth/logout', {});
    } finally {
      // Stateless JWT: nothing to invalidate server-side, so the client
      // discarding the token is what actually ends the session. Always
      // clear it, even if the audit-log call above failed.
      localStorage.removeItem('accessToken');
      localStorage.removeItem('user');
    }
  }

};

export default authService;