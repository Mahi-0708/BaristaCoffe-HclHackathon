import React, { useEffect } from 'react';

// ═══════════════════════════════════════════════════════════════════════════
// OAUTH CALLBACK HANDLER
// ═══════════════════════════════════════════════════════════════════════════
function OAuthCallback({ onSuccess }) {
    useEffect(() => {
        const params = new URLSearchParams(window.location.search);
        const token = params.get('token');
        const username = params.get('username');

        if (token && username) {
            localStorage.setItem('token', token);
            localStorage.setItem('username', username);
            onSuccess({ token, username });
            // Clear URL params
            window.history.replaceState({}, document.title, '/');
        }
    }, [onSuccess]);

    return (
        <div className="auth-page">
            <div className="auth-container">
                <h1>☕ Coffee Shop</h1>
                <h2>Signing you in...</h2>
            </div>
        </div>
    );
}

export default OAuthCallback;
