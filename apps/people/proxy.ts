import { NextResponse } from 'next/server';
import type { NextRequest } from 'next/server';

function hasHrmsSessionCookie(request: NextRequest) {
  return request.cookies.has('QE_HRMS_SESSION') || request.cookies.has('QE_HRMS_REFRESH');
}

export function proxy(request: NextRequest) {
  const path = request.nextUrl.pathname;
  const hasSession = hasHrmsSessionCookie(request);
  if (path === '/login' && hasSession) {
    return NextResponse.redirect(new URL('/', request.url));
  }
  if (path !== '/login' && !hasSession) {
    return NextResponse.redirect(new URL('/login', request.url));
  }
  return NextResponse.next();
}

export const config = {
  matcher: [
    '/',
    '/login',
    '/access/:path*',
    '/assignments/:path*',
    '/attendance/:path*',
    '/change-password/:path*',
    '/course-access/:path*',
    '/finance/:path*',
    '/institutions/:path*',
    '/my-classes/:path*',
    '/notifications/:path*',
    '/payroll/:path*',
    '/qa/:path*',
    '/self-service/:path*',
    '/workforce/:path*',
  ],
};
